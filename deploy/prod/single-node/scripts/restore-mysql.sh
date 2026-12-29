#!/usr/bin/env bash
set -Eeuo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
COMPOSE_FILE="${COMPOSE_FILE:-${SCRIPT_DIR}/../docker-compose.yml}"
ENV_FILE="${ENV_FILE:-${SCRIPT_DIR}/../.env}"

if [[ -f "${ENV_FILE}" ]]; then
  set -a
  # shellcheck disable=SC1090
  source "${ENV_FILE}"
  set +a
fi

SOURCE_DB="${DB_NAME:-${MYSQL_DATABASE:-ld_distro_dms}}"
FULL_FILE=""
TARGET_DB="${SOURCE_DB}_restore_drill"
BINLOG_DIR=""
STOP_DATETIME=""
AUTO_YES=0

usage() {
  cat >&2 <<'EOF'
Usage: restore-mysql.sh --full <path.sql.gz> [options]

Options:
  --full <path.sql.gz>           Required. Full backup archive (.sql.gz); verifies <file>.sha256 before restore.
  --target-db <db_name>          Target database name (default: <DB_NAME>_restore_drill).
  --binlog-dir <dir>             Optional. Directory containing archived binlog files for PITR replay.
  --stop-datetime <datetime>     Optional. PITR stop time in "YYYY-MM-DD HH:MM:SS" format.
  --yes                          Skip interactive confirmation prompt.
  -h, --help                     Show this help message.
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --full)
      [[ $# -ge 2 ]] || { echo "[restore] --full requires a value" >&2; exit 2; }
      FULL_FILE="$2"
      shift 2
      ;;
    --target-db)
      [[ $# -ge 2 ]] || { echo "[restore] --target-db requires a value" >&2; exit 2; }
      TARGET_DB="$2"
      shift 2
      ;;
    --binlog-dir)
      [[ $# -ge 2 ]] || { echo "[restore] --binlog-dir requires a value" >&2; exit 2; }
      BINLOG_DIR="$2"
      shift 2
      ;;
    --stop-datetime)
      [[ $# -ge 2 ]] || { echo "[restore] --stop-datetime requires a value" >&2; exit 2; }
      STOP_DATETIME="$2"
      shift 2
      ;;
    --yes)
      AUTO_YES=1
      shift
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      echo "[restore] unknown argument: $1" >&2
      usage
      exit 2
      ;;
  esac
done

if [[ -z "${FULL_FILE}" ]]; then
  echo "[restore] --full is required" >&2
  usage
  exit 2
fi

if [[ ! -f "${FULL_FILE}" ]]; then
  echo "[restore] full backup file not found: ${FULL_FILE}" >&2
  exit 1
fi

if ! [[ "${TARGET_DB}" =~ ^[A-Za-z0-9_]+$ ]]; then
  echo "[restore] invalid --target-db name (allowed: A-Za-z0-9_): ${TARGET_DB}" >&2
  exit 2
fi

if [[ -n "${STOP_DATETIME}" ]]; then
  if ! [[ "${STOP_DATETIME}" =~ ^[0-9]{4}-[0-9]{2}-[0-9]{2}[[:space:]][0-9]{2}:[0-9]{2}:[0-9]{2}$ ]]; then
    echo "[restore] --stop-datetime must match \"YYYY-MM-DD HH:MM:SS\": ${STOP_DATETIME}" >&2
    exit 2
  fi
  if [[ -z "${BINLOG_DIR}" ]]; then
    echo "[restore] --stop-datetime requires --binlog-dir" >&2
    exit 2
  fi
fi

if [[ -n "${BINLOG_DIR}" && ! -d "${BINLOG_DIR}" ]]; then
  echo "[restore] binlog directory not found: ${BINLOG_DIR}" >&2
  exit 1
fi

if [[ ! -f "${COMPOSE_FILE}" ]]; then
  echo "[restore] compose file not found: ${COMPOSE_FILE}" >&2
  exit 1
fi

sha256_digest() {
  local file="$1"
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "${file}" | awk '{print $1}'
  elif command -v shasum >/dev/null 2>&1; then
    shasum -a 256 "${file}" | awk '{print $1}'
  else
    echo "[restore] neither sha256sum nor shasum is available" >&2
    return 1
  fi
}

verify_checksum() {
  local file="$1"
  local checksum_file="${file}.sha256"
  if [[ ! -f "${checksum_file}" ]]; then
    echo "[restore] checksum file not found: ${checksum_file}" >&2
    return 1
  fi
  local expected actual
  expected="$(awk '{print $1}' "${checksum_file}" 2>/dev/null || true)"
  actual="$(sha256_digest "${file}")"
  if [[ -z "${expected}" || "${expected}" != "${actual}" ]]; then
    echo "[restore] checksum mismatch for ${file}" >&2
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

verify_checksum "${FULL_FILE}"

full_size="$(wc -c < "${FULL_FILE}" | tr -d ' ')"
echo "=== MySQL Restore Summary ==="
echo "Compose file : ${COMPOSE_FILE}"
echo "Source DB    : ${SOURCE_DB}"
echo "Target DB    : ${TARGET_DB}"
echo "Full backup  : ${FULL_FILE} (${full_size} bytes, sha256 OK)"
if [[ -n "${BINLOG_DIR}" ]]; then
  echo "Binlog dir   : ${BINLOG_DIR}"
  echo "Stop datetime: ${STOP_DATETIME:-<end of available binlogs>}"
else
  echo "PITR replay  : disabled"
fi
if [[ "${TARGET_DB}" == "${SOURCE_DB}" ]]; then
  echo "WARNING      : Target DB matches production DB (${SOURCE_DB})!"
fi
echo "============================="

if (( AUTO_YES == 0 )); then
  if [[ ! -t 0 ]]; then
    echo "[restore] non-interactive shell requires --yes to proceed" >&2
    exit 2
  fi
  printf 'Type "yes" to proceed with restore into %s: ' "${TARGET_DB}"
  read -r answer
  if [[ "${answer}" != "yes" ]]; then
    echo "[restore] aborted by user" >&2
    exit 1
  fi
fi

echo "[restore] ensuring target database ${TARGET_DB} exists"
container_exec sh -c 'MYSQL_PWD="${MYSQL_ROOT_PASSWORD:-}" exec mysql -uroot --default-character-set=utf8mb4 -e "$1"' \
  sh "CREATE DATABASE IF NOT EXISTS \`${TARGET_DB}\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"

echo "[restore] importing full backup into ${TARGET_DB}"
gzip -dc "${FULL_FILE}" | container_exec sh -c 'MYSQL_PWD="${MYSQL_ROOT_PASSWORD:-}" exec mysql -uroot --default-character-set=utf8mb4 "$1"' sh "${TARGET_DB}"
echo "[restore] full backup import completed"

if [[ -n "${BINLOG_DIR}" ]]; then
  local_start_line="$(gzip -dc "${FULL_FILE}" | head -n 80 | grep -E "CHANGE (REPLICATION SOURCE|MASTER) TO" | head -n 1 || true)"
  start_file=""
  start_pos=""
  if [[ -n "${local_start_line}" ]]; then
    start_file="$(printf '%s\n' "${local_start_line}" | sed -nE "s/.*(SOURCE|MASTER)_LOG_FILE='([^']+)'.*/\2/p")"
    start_pos="$(printf '%s\n' "${local_start_line}" | sed -nE "s/.*(SOURCE|MASTER)_LOG_POS=([0-9]+).*/\2/p")"
  fi

  declare -a replay_files=()
  while IFS= read -r f; do
    [[ -n "${f}" ]] || continue
    base="$(basename "${f}")"
    if [[ -n "${start_file}" && "${base}" < "${start_file}" ]]; then
      continue
    fi
    if [[ -f "${f}.sha256" ]]; then
      verify_checksum "${f}"
    fi
    replay_files+=("${f}")
  done < <(find "${BINLOG_DIR}" -maxdepth 1 -type f ! -name '*.sha256' ! -name '*.tmp.*' | sort)

  if (( ${#replay_files[@]} == 0 )); then
    echo "[restore] no binlog files to replay in ${BINLOG_DIR}"
  else
    echo "[restore] replaying ${#replay_files[@]} binlog file(s) (start_file=${start_file:-auto}, start_pos=${start_pos:-auto})"
    for idx in "${!replay_files[@]}"; do
      binlog_path="${replay_files[$idx]}"
      binlog_base="$(basename "${binlog_path}")"
      declare -a binlog_args=(--no-defaults "--database=${SOURCE_DB}")
      if [[ "${TARGET_DB}" != "${SOURCE_DB}" ]]; then
        binlog_args+=("--rewrite-db=${SOURCE_DB}->${TARGET_DB}")
      fi
      if [[ -n "${start_file}" && "${binlog_base}" == "${start_file}" && -n "${start_pos}" ]]; then
        binlog_args+=("--start-position=${start_pos}")
      fi
      if [[ -n "${STOP_DATETIME}" ]]; then
        binlog_args+=("--stop-datetime=${STOP_DATETIME}")
      fi

      echo "[restore] replaying ${binlog_base}"
      cat "${binlog_path}" \
        | container_exec mysqlbinlog "${binlog_args[@]}" - \
        | container_exec sh -c 'MYSQL_PWD="${MYSQL_ROOT_PASSWORD:-}" exec mysql -uroot --default-character-set=utf8mb4 "$1"' sh "${TARGET_DB}"
    done
    echo "[restore] PITR binlog replay completed"
  fi
fi

echo "[restore] done: target_db=${TARGET_DB}"
