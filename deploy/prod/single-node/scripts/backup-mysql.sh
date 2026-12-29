#!/usr/bin/env bash
set -Eeuo pipefail
umask 077

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
COMPOSE_FILE="${COMPOSE_FILE:-${SCRIPT_DIR}/../docker-compose.yml}"
ENV_FILE="${ENV_FILE:-${SCRIPT_DIR}/../.env}"
MODE="${1:-}"
PARTIAL_FILE=""

if [[ -f "${ENV_FILE}" ]]; then
  set -a
  # shellcheck disable=SC1090
  source "${ENV_FILE}"
  set +a
fi

DATA_ROOT="${DATA_ROOT:-/data/dms}"
BACKUP_DIR="${BACKUP_DIR:-${DATA_ROOT}/backup/mysql}"
BACKUP_STATE_DIR="${BACKUP_STATE_DIR:-${DATA_ROOT}/backup/state}"
BACKUP_RETENTION_DAYS="${BACKUP_RETENTION_DAYS:-30}"
REMOTE_SYNC_TARGET="${REMOTE_SYNC_TARGET:-}"
ALERT_WEBHOOK_URL="${ALERT_WEBHOOK_URL:-}"
DB_NAME="${DB_NAME:-${MYSQL_DATABASE:-ld_distro_dms}}"
BINLOG_FLUSH_MIN_BYTES="${BINLOG_FLUSH_MIN_BYTES:-512}"
LOCK_FILE="${BACKUP_STATE_DIR}/backup-mysql.lock"

usage() {
  echo "Usage: $0 {full|binlog}" >&2
}

json_escape() {
  printf '%s' "$1" \
    | sed -e 's/\\/\\\\/g' -e 's/"/\\"/g' -e 's/	/\\t/g' \
    | awk 'BEGIN { ORS = "" } NR > 1 { printf "\\n" } { printf "%s", $0 }'
}

alert_failure() {
  local exit_code=$?
  local line="${1:-unknown}"
  trap - ERR
  if [[ -n "${PARTIAL_FILE}" ]]; then
    rm -f "${PARTIAL_FILE}" 2>/dev/null || true
  fi
  local message="[dms-backup] failure host=$(hostname) mode=${MODE:-unknown} line=${line} exit=${exit_code} time=$(date '+%F %T')"
  echo "${message}" >&2
  if [[ -n "${ALERT_WEBHOOK_URL}" ]] && command -v curl >/dev/null 2>&1; then
    local payload
    payload=$(printf '{"msgtype":"text","text":{"content":"%s"}}' "$(json_escape "${message}")")
    curl -fsS --max-time 5 -H 'Content-Type: application/json' -d "${payload}" "${ALERT_WEBHOOK_URL}" >/dev/null 2>&1 || true
  fi
  exit "${exit_code}"
}

trap 'alert_failure "${LINENO}"' ERR

require_integer() {
  local name="$1"
  local value="$2"
  if ! [[ "${value}" =~ ^[0-9]+$ ]]; then
    echo "[backup] ${name} must be a non-negative integer, got: ${value}" >&2
    return 1
  fi
}

compose() {
  if [[ -f "${ENV_FILE}" ]]; then
    docker compose --env-file "${ENV_FILE}" -f "${COMPOSE_FILE}" "$@"
  else
    docker compose -f "${COMPOSE_FILE}" "$@"
  fi
}

container_exec() {
  compose exec -T mysql "$@"
}

mysql_query() {
  local sql="$1"
  container_exec sh -c 'MYSQL_PWD="${MYSQL_ROOT_PASSWORD:-}" exec mysql -uroot --batch --skip-column-names --default-character-set=utf8mb4 -e "$1"' sh "${sql}"
}

sha256_digest() {
  local file="$1"
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "${file}" | awk '{print $1}'
  elif command -v shasum >/dev/null 2>&1; then
    shasum -a 256 "${file}" | awk '{print $1}'
  else
    echo "[backup] neither sha256sum nor shasum is available" >&2
    return 1
  fi
}

write_checksum() {
  local file="$1"
  local digest base
  digest="$(sha256_digest "${file}")"
  base="$(basename "${file}")"
  printf '%s  %s\n' "${digest}" "${base}" > "${file}.sha256"
}

verify_checksum() {
  local file="$1"
  local expected actual
  [[ -f "${file}" && -f "${file}.sha256" ]] || return 1
  expected="$(awk '{print $1}' "${file}.sha256" 2>/dev/null || true)"
  actual="$(sha256_digest "${file}")" || return 1
  [[ -n "${expected}" && "${expected}" == "${actual}" ]]
}

cleanup_old_files() {
  local dir="$1"
  [[ -d "${dir}" ]] || return 0
  find "${dir}" -type f -mtime +"${BACKUP_RETENTION_DAYS}" -delete
}

sync_remote() {
  if [[ -z "${REMOTE_SYNC_TARGET}" ]]; then
    echo "[backup] REMOTE_SYNC_TARGET is not configured; remote sync skipped."
    return 0
  fi
  if ! command -v rsync >/dev/null 2>&1; then
    echo "[backup] rsync is required for REMOTE_SYNC_TARGET but was not found" >&2
    return 1
  fi
  rsync -a --timeout=60 "${BACKUP_DIR%/}/" "${REMOTE_SYNC_TARGET}"
  echo "[backup] remote sync completed: ${REMOTE_SYNC_TARGET}"
}

acquire_lock() {
  if command -v flock >/dev/null 2>&1; then
    exec 9>"${LOCK_FILE}"
    if ! flock -n 9; then
      echo "[backup] another backup process is running; skipping."
      exit 0
    fi
  fi
}

run_full_backup() {
  local timestamp target tmp
  timestamp="$(date +%Y%m%d-%H%M%S)"
  target="${BACKUP_DIR}/full/dms-full-${timestamp}.sql.gz"
  tmp="${target}.tmp.$$"

  echo "[full] exporting database ${DB_NAME} with mysqldump"
  PARTIAL_FILE="${tmp}"
  if ! container_exec sh -c 'MYSQL_PWD="${MYSQL_ROOT_PASSWORD:-}" exec mysqldump -uroot --single-transaction --source-data=2 --routines --triggers --events --hex-blob --default-character-set=utf8mb4 "$1"' sh "${DB_NAME}" | gzip -c > "${tmp}"; then
    rm -f "${tmp}"
    PARTIAL_FILE=""
    echo "[full] mysqldump failed" >&2
    return 1
  fi
  PARTIAL_FILE=""
  mv "${tmp}" "${target}"
  write_checksum "${target}"
  if ! verify_checksum "${target}"; then
    echo "[full] checksum verification failed for ${target}" >&2
    return 1
  fi

  cleanup_old_files "${BACKUP_DIR}/full"
  sync_remote
  date +%s > "${BACKUP_STATE_DIR}/last_full_success"
  echo "[full] backup completed: ${target}"
}

run_binlog_backup() {
  local binlog_dir="${BACKUP_DIR}/binlog"
  local binlog_list last_size line binlog target tmp copied=0 skipped=0 count i
  local -a binlogs=()

  binlog_list="$(mysql_query "SHOW BINARY LOGS")"
  last_size="$(printf '%s\n' "${binlog_list}" | awk 'END {print $2}')"
  if [[ "${last_size:-0}" =~ ^[0-9]+$ ]] && (( last_size > BINLOG_FLUSH_MIN_BYTES )); then
    mysql_query "FLUSH BINARY LOGS" >/dev/null
    binlog_list="$(mysql_query "SHOW BINARY LOGS")"
  fi

  while IFS= read -r line; do
    [[ -n "${line}" ]] || continue
    binlogs+=("$(printf '%s\n' "${line}" | awk '{print $1}')")
  done <<< "${binlog_list}"

  count="${#binlogs[@]}"
  if (( count <= 1 )); then
    echo "[binlog] no completed binlog files to copy yet"
  else
    for (( i=0; i<count-1; i++ )); do
      binlog="${binlogs[$i]}"
      if ! [[ "${binlog}" =~ ^[A-Za-z0-9][A-Za-z0-9._-]*$ ]]; then
        echo "[binlog] unsafe binlog name reported by MySQL: ${binlog}" >&2
        return 1
      fi
      target="${binlog_dir}/${binlog}"
      if verify_checksum "${target}" >/dev/null 2>&1; then
        skipped=$((skipped + 1))
        continue
      fi

      tmp="${target}.tmp.$$"
      PARTIAL_FILE="${tmp}"
      if ! container_exec cat "/var/lib/mysql/${binlog}" > "${tmp}"; then
        rm -f "${tmp}"
        PARTIAL_FILE=""
        echo "[binlog] failed to copy ${binlog}" >&2
        return 1
      fi
      PARTIAL_FILE=""
      mv "${tmp}" "${target}"
      write_checksum "${target}"
      if ! verify_checksum "${target}"; then
        echo "[binlog] checksum verification failed for ${target}" >&2
        return 1
      fi
      copied=$((copied + 1))
    done
  fi

  cleanup_old_files "${binlog_dir}"
  sync_remote
  date +%s > "${BACKUP_STATE_DIR}/last_binlog_success"
  echo "[binlog] backup completed: copied=${copied} skipped=${skipped}"
}

case "${MODE}" in
  full|binlog) ;;
  -h|--help)
    usage
    exit 0
    ;;
  *)
    usage
    exit 2
    ;;
esac

require_integer BACKUP_RETENTION_DAYS "${BACKUP_RETENTION_DAYS}"
require_integer BINLOG_FLUSH_MIN_BYTES "${BINLOG_FLUSH_MIN_BYTES}"

if [[ ! -f "${COMPOSE_FILE}" ]]; then
  echo "[backup] compose file not found: ${COMPOSE_FILE}" >&2
  exit 1
fi

mkdir -p "${BACKUP_DIR}/full" "${BACKUP_DIR}/binlog" "${BACKUP_STATE_DIR}"
acquire_lock

case "${MODE}" in
  full) run_full_backup ;;
  binlog) run_binlog_backup ;;
esac
