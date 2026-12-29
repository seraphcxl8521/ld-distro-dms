#!/usr/bin/env bash
set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
COMPOSE_FILE="${COMPOSE_FILE:-${SCRIPT_DIR}/../docker-compose.yml}"
ENV_FILE="${ENV_FILE:-${SCRIPT_DIR}/../.env}"

if [[ -f "${ENV_FILE}" ]]; then
  set -a
  # shellcheck disable=SC1090
  source "${ENV_FILE}"
  set +a
fi

PUBLIC_PORT="${PUBLIC_PORT:-10020}"
DATA_ROOT="${DATA_ROOT:-/data/dms}"
BACKUP_STATE_DIR="${BACKUP_STATE_DIR:-${DATA_ROOT}/backup-state}"
DISK_THRESHOLD_PCT="${DISK_THRESHOLD_PCT:-80}"
MYSQL_CONN_THRESHOLD_PCT="${MYSQL_CONN_THRESHOLD_PCT:-80}"
REDIS_MEMORY_THRESHOLD_PCT="${REDIS_MEMORY_THRESHOLD_PCT:-80}"
BACKUP_FULL_MAX_AGE_HOURS="${BACKUP_FULL_MAX_AGE_HOURS:-26}"
BACKUP_BINLOG_MAX_AGE_MINUTES="${BACKUP_BINLOG_MAX_AGE_MINUTES:-20}"
PAYOUT_STUCK_MINUTES="${PAYOUT_STUCK_MINUTES:-30}"
SKIP_BACKUP_CHECK="${SKIP_BACKUP_CHECK:-false}"
ALERT_WEBHOOK_URL="${ALERT_WEBHOOK_URL:-}"
ALERT_WEBHOOK_TYPE="${ALERT_WEBHOOK_TYPE:-generic}"
ALERT_LOG_FILE="${ALERT_LOG_FILE:-/var/log/dms-ops-alert.log}"
DB_NAME="${DB_NAME:-ld_distro_dms}"
REDIS_PASSWORD="${REDIS_PASSWORD:-}"

if [[ -n "${DB_USERNAME:-}" ]]; then
  default_mysql_user="${DB_USERNAME}"
  default_mysql_password="${DB_PASSWORD:-}"
else
  default_mysql_user="root"
  default_mysql_password="${MYSQL_ROOT_PASSWORD:-}"
fi
MYSQL_MONITOR_USER="${MYSQL_MONITOR_USER:-${default_mysql_user}}"
MYSQL_MONITOR_PASSWORD="${MYSQL_MONITOR_PASSWORD:-${default_mysql_password}}"

NODE_NAME="$(hostname 2>/dev/null || printf 'unknown-host')"
ALERTS=()

add_alert() {
  ALERTS+=("$1")
}

normalize_positive_int() {
  local name="$1"
  local default_value="$2"
  local label="$3"
  local value="${!name:-}"
  if [[ ! "${value}" =~ ^[0-9]+$ ]] || (( value <= 0 )); then
    add_alert "告警阈值配置无效：${label}，已按默认值 ${default_value} 处理"
    printf -v "${name}" '%s' "${default_value}"
  fi
}

normalize_positive_int DISK_THRESHOLD_PCT 80 "DISK_THRESHOLD_PCT"
normalize_positive_int MYSQL_CONN_THRESHOLD_PCT 80 "MYSQL_CONN_THRESHOLD_PCT"
normalize_positive_int REDIS_MEMORY_THRESHOLD_PCT 80 "REDIS_MEMORY_THRESHOLD_PCT"
normalize_positive_int BACKUP_FULL_MAX_AGE_HOURS 26 "BACKUP_FULL_MAX_AGE_HOURS"
normalize_positive_int BACKUP_BINLOG_MAX_AGE_MINUTES 20 "BACKUP_BINLOG_MAX_AGE_MINUTES"
normalize_positive_int PAYOUT_STUCK_MINUTES 30 "PAYOUT_STUCK_MINUTES"

compose() {
  if [[ -f "${ENV_FILE}" ]]; then
    docker compose --env-file "${ENV_FILE}" -f "${COMPOSE_FILE}" "$@"
  else
    docker compose -f "${COMPOSE_FILE}" "$@"
  fi
}

COMPOSE_RUNNING_SERVICES=""
compose_ready=true
if [[ ! -f "${COMPOSE_FILE}" ]]; then
  add_alert "Docker Compose 文件不存在：${COMPOSE_FILE}"
  compose_ready=false
elif ! command -v docker >/dev/null 2>&1; then
  add_alert "Docker CLI 不可用，无法检查容器状态"
  compose_ready=false
else
  if ! COMPOSE_RUNNING_SERVICES="$(compose ps --status running --services 2>/dev/null)"; then
    add_alert "Docker Compose 服务状态读取失败"
    compose_ready=false
  fi
fi

is_running() {
  printf '%s\n' "${COMPOSE_RUNNING_SERVICES}" | grep -qx "$1"
}

if [[ "${compose_ready}" == true ]]; then
  for service in dms-web dms-app mysql redis; do
    if ! is_running "${service}"; then
      add_alert "容器未运行：${service}"
    fi
  done
fi

readiness_body="$(curl -fsS --max-time 5 http://127.0.0.1:18080/actuator/health/readiness 2>/dev/null || true)"
if ! printf '%s' "${readiness_body}" | grep -q '"status":"UP"'; then
  add_alert "dms-app readiness 探针非 UP：http://127.0.0.1:18080/actuator/health/readiness"
fi

public_http_code="$(curl -sS --max-time 5 -o /dev/null -w '%{http_code}' "http://127.0.0.1:${PUBLIC_PORT}/" 2>/dev/null || true)"
if [[ "${public_http_code}" != "200" ]]; then
  add_alert "dms-web 首页 HTTP 状态异常：http://127.0.0.1:${PUBLIC_PORT}/ 返回 ${public_http_code:-无响应}，期望 200"
fi

mysql_query() {
  compose exec -T -e "MYSQL_PWD=${MYSQL_MONITOR_PASSWORD}" mysql \
    mysql --default-character-set=utf8mb4 -h127.0.0.1 -u"${MYSQL_MONITOR_USER}" -Nse "$1" "${DB_NAME}" 2>/dev/null
}

mysql_ping_ok=false
if [[ "${compose_ready}" == true ]] && is_running mysql; then
  if compose exec -T -e "MYSQL_PWD=${MYSQL_MONITOR_PASSWORD}" mysql \
      mysqladmin ping -h127.0.0.1 -u"${MYSQL_MONITOR_USER}" --silent >/dev/null 2>&1; then
    mysql_ping_ok=true
  else
    add_alert "MySQL mysqladmin ping 存活检查失败"
  fi
fi

if [[ "${mysql_ping_ok}" == true ]]; then
  threads_connected="$(mysql_query "SHOW GLOBAL STATUS LIKE 'Threads_connected'" | awk 'NR == 1 { print $2 }')"
  max_connections="$(mysql_query "SHOW GLOBAL VARIABLES LIKE 'max_connections'" | awk 'NR == 1 { print $2 }')"
  if [[ ! "${threads_connected}" =~ ^[0-9]+$ || ! "${max_connections}" =~ ^[0-9]+$ || "${max_connections}" == "0" ]]; then
    add_alert "MySQL 连接数查询失败"
  else
    mysql_conn_pct=$(( threads_connected * 100 / max_connections ))
    if (( mysql_conn_pct > MYSQL_CONN_THRESHOLD_PCT )); then
      add_alert "MySQL 连接数水位过高：${threads_connected}/${max_connections}（${mysql_conn_pct}%，阈值 ${MYSQL_CONN_THRESHOLD_PCT}%）"
    fi
  fi
fi

redis_cli() {
  if [[ -n "${REDIS_PASSWORD}" ]]; then
    compose exec -T -e "REDISCLI_AUTH=${REDIS_PASSWORD}" redis redis-cli "$@"
  else
    compose exec -T redis redis-cli "$@"
  fi
}

if [[ "${compose_ready}" == true ]] && is_running redis; then
  redis_ping_output="$(redis_cli --no-auth-warning PING 2>/dev/null | tr -d '\r' || true)"
  if [[ "${redis_ping_output}" != "PONG" ]]; then
    add_alert "Redis PING 存活检查失败"
  else
    redis_info="$(redis_cli --no-auth-warning INFO memory 2>/dev/null || true)"
    used_memory="$(printf '%s\n' "${redis_info}" | awk -F: '/^used_memory:/ { gsub("\r", "", $2); print $2; exit }')"
    maxmemory="$(printf '%s\n' "${redis_info}" | awk -F: '/^maxmemory:/ { gsub("\r", "", $2); print $2; exit }')"
    if [[ ! "${used_memory}" =~ ^[0-9]+$ || ! "${maxmemory}" =~ ^[0-9]+$ ]]; then
      add_alert "Redis 内存信息读取失败"
    elif (( maxmemory == 0 )); then
      add_alert "Redis 未配置 maxmemory，无法计算内存使用率"
    else
      redis_memory_pct=$(( used_memory * 100 / maxmemory ))
      if (( redis_memory_pct > REDIS_MEMORY_THRESHOLD_PCT )); then
        add_alert "Redis 内存使用率过高：${redis_memory_pct}%（阈值 ${REDIS_MEMORY_THRESHOLD_PCT}%）"
      fi
    fi
  fi
fi

resolve_existing_path() {
  local target="$1"
  while [[ ! -e "${target}" && "${target}" != "/" ]]; do
    target="$(dirname "${target}")"
  done
  printf '%s' "${target}"
}

disk_stat() {
  df -P "$1" 2>/dev/null | awk 'NR == 2 { usage=$5; gsub("%", "", usage); mount=$6; for (i=7; i<=NF; i++) mount=mount " " $i; print usage "|" mount }'
}

check_disk_stat() {
  local label="$1"
  local stat="$2"
  local usage mount
  if [[ -z "${stat}" ]]; then
    add_alert "磁盘水位读取失败：${label}"
    return
  fi
  usage="${stat%%|*}"
  mount="${stat#*|}"
  if [[ ! "${usage}" =~ ^[0-9]+$ || -z "${mount}" ]]; then
    add_alert "磁盘水位解析失败：${label}"
    return
  fi
  if (( usage > DISK_THRESHOLD_PCT )); then
    add_alert "磁盘水位过高：${label} 挂载点 ${mount} 使用率 ${usage}%（阈值 ${DISK_THRESHOLD_PCT}%）"
  fi
}

root_disk_stat="$(disk_stat /)"
data_root_target="$(resolve_existing_path "${DATA_ROOT}")"
data_disk_stat="$(disk_stat "${data_root_target}")"
check_disk_stat "/" "${root_disk_stat}"
root_disk_mount="${root_disk_stat#*|}"
data_disk_mount="${data_disk_stat#*|}"
if [[ -z "${root_disk_mount}" || "${data_disk_mount}" != "${root_disk_mount}" ]]; then
  check_disk_stat "${DATA_ROOT}" "${data_disk_stat}"
fi

check_backup_freshness() {
  local label="$1"
  local marker="$2"
  local max_age_seconds="$3"
  local last_epoch age
  if [[ ! -f "${marker}" ]]; then
    add_alert "备份状态文件缺失：${label}（${marker}）"
    return
  fi
  last_epoch="$(tr -d '[:space:]' < "${marker}" 2>/dev/null || true)"
  if [[ ! "${last_epoch}" =~ ^[0-9]+$ ]]; then
    add_alert "备份状态文件无效：${label}（${marker}）"
    return
  fi
  age=$(( $(date +%s) - last_epoch ))
  if (( age < 0 )); then
    add_alert "备份状态时间戳异常：${label} 时间戳晚于当前时间"
    return
  fi
  if (( age > max_age_seconds )); then
    add_alert "备份新鲜度异常：${label} 已 ${age} 秒未成功（阈值 ${max_age_seconds} 秒）"
  fi
}

skip_backup_check_normalized="$(printf '%s' "${SKIP_BACKUP_CHECK}" | tr '[:upper:]' '[:lower:]')"
if [[ "${skip_backup_check_normalized}" != true ]]; then
  check_backup_freshness "MySQL 全量备份" "${BACKUP_STATE_DIR}/last_full_success" $(( BACKUP_FULL_MAX_AGE_HOURS * 3600 ))
  check_backup_freshness "MySQL Binlog 备份" "${BACKUP_STATE_DIR}/last_binlog_success" $(( BACKUP_BINLOG_MAX_AGE_MINUTES * 60 ))
fi

if [[ "${mysql_ping_ok}" == true ]]; then
  outbox_failed_count="$(mysql_query "SELECT COUNT(*) FROM cmn_outbox_event WHERE status = 'FAILED'" | awk 'NR == 1 { print $1 }')"
  if [[ ! "${outbox_failed_count}" =~ ^[0-9]+$ ]]; then
    add_alert "Outbox 死信数量查询失败"
  elif (( outbox_failed_count > 0 )); then
    add_alert "Outbox 死信堆积：cmn_outbox_event FAILED 共 ${outbox_failed_count} 条"
  fi

  payout_stuck_count="$(mysql_query "SELECT COUNT(*) FROM stl_payout_order WHERE status = 'PAYING' AND created_at < (NOW(3) - INTERVAL ${PAYOUT_STUCK_MINUTES} MINUTE)" | awk 'NR == 1 { print $1 }')"
  if [[ ! "${payout_stuck_count}" =~ ^[0-9]+$ ]]; then
    add_alert "打款滞留数量查询失败"
  elif (( payout_stuck_count > 0 )); then
    add_alert "打款执行单滞留：stl_payout_order PAYING 超过 ${PAYOUT_STUCK_MINUTES} 分钟共 ${payout_stuck_count} 条"
  fi
fi

if (( ${#ALERTS[@]} == 0 )); then
  printf 'DMS ops alert check passed on %s.\n' "${NODE_NAME}"
  exit 0
fi

alert_timestamp="$(date '+%Y-%m-%d %H:%M:%S %z')"
message="【DMS 单机运维告警】"
message+=$'\n'"时间：${alert_timestamp}"
message+=$'\n'"主机：${NODE_NAME}"
message+=$'\n'"异常明细："
for alert in "${ALERTS[@]}"; do
  message+=$'\n'"- ${alert}"
done

printf '%s\n' "${message}" >&2

json_escape() {
  printf '%s' "$1" \
    | sed -e 's/\\/\\\\/g' -e 's/"/\\"/g' -e 's/\t/\\t/g' \
    | awk 'BEGIN { ORS = "" } NR > 1 { printf "\\n" } { printf "%s", $0 }'
}

write_alert_log() {
  local log_dir
  log_dir="$(dirname "${ALERT_LOG_FILE}")"
  if [[ ! -d "${log_dir}" ]] && ! mkdir -p "${log_dir}" 2>/dev/null; then
    printf '告警日志目录不可写：%s\n' "${log_dir}" >&2
    return 1
  fi
  if ! printf '%s\n\n' "${message}" >> "${ALERT_LOG_FILE}" 2>/dev/null; then
    printf '告警日志写入失败：%s\n' "${ALERT_LOG_FILE}" >&2
    return 1
  fi
  return 0
}

webhook_sent=false
webhook_type_normalized="$(printf '%s' "${ALERT_WEBHOOK_TYPE}" | tr '[:upper:]' '[:lower:]')"
if [[ -n "${ALERT_WEBHOOK_URL}" ]]; then
  escaped_message="$(json_escape "${message}")"
  payload=""
  case "${webhook_type_normalized}" in
    generic)
      payload="$(printf '{"text":"%s"}' "${escaped_message}")"
      ;;
    feishu)
      payload="$(printf '{"msg_type":"text","content":{"text":"%s"}}' "${escaped_message}")"
      ;;
    dingtalk|wecom)
      payload="$(printf '{"msgtype":"text","text":{"content":"%s"}}' "${escaped_message}")"
      ;;
    *)
      printf 'ALERT_WEBHOOK_TYPE 配置无效\n' >&2
      ;;
  esac
  if [[ -n "${payload}" ]]; then
    if curl -fsS --max-time 5 -H 'Content-Type: application/json' -d "${payload}" "${ALERT_WEBHOOK_URL}" >/dev/null 2>&1; then
      webhook_sent=true
    else
      printf '告警 Webhook 推送失败\n' >&2
    fi
  fi
fi

if [[ "${webhook_sent}" != true ]]; then
  write_alert_log || true
fi

exit 1
