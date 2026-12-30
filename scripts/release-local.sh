#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEPLOY_DIR="${DEPLOY_DIR:-${ROOT_DIR}/deploy/prod/single-node}"
COMPOSE_FILE="${COMPOSE_FILE:-${DEPLOY_DIR}/docker-compose.yml}"
ENV_FILE="${ENV_FILE:-${DEPLOY_DIR}/.env}"
ROLLBACK_FILE="${ROLLBACK_FILE:-${DEPLOY_DIR}/.last_release_tag}"
RELEASE_MODE="${RELEASE_MODE:-build}"

usage() {
  echo "Usage: RELEASE_MODE=build|pull|load $0 <image-tag>" >&2
  echo "       $0 --rollback [previous-tag]" >&2
}

fail() {
  echo "$1" >&2
  exit 1
}

dotenv_value() {
  local key="$1" line
  line="$(grep -E "^${key}=" "${ENV_FILE}" 2>/dev/null | tail -n 1 || true)"
  line="${line#*=}"
  line="${line%$'\r'}"
  printf '%s' "${line}"
}

if [[ -z "${PUBLIC_URL+x}" ]]; then
  public_port="$(dotenv_value PUBLIC_PORT || true)"
  PUBLIC_URL="http://127.0.0.1:${public_port:-10020}/"
fi

check_prerequisites() {
  [[ -f "${ENV_FILE}" ]] || fail "Missing ${ENV_FILE}"
  [[ -f "${COMPOSE_FILE}" ]] || fail "Missing ${COMPOSE_FILE}"
  command -v docker >/dev/null 2>&1 || fail "Need docker"
  command -v curl >/dev/null 2>&1 || fail "Need curl"
}

compose() {
  IMAGE_TAG="${TAG}" docker compose -f "${COMPOSE_FILE}" --env-file "${ENV_FILE}" "$@"
}

validate_tag() {
  local tag="$1"
  [[ -n "${tag}" ]] || fail "Image tag must not be empty"
  [[ "${tag}" != "latest" ]] || fail "TAG=latest is not allowed"
  [[ "${tag}" != *[[:space:]]* ]] || fail "Image tag must not contain whitespace"
}

validate_release_mode() {
  case "${RELEASE_MODE}" in
    build|pull|load) ;;
    *) fail "RELEASE_MODE must be build, pull or load" ;;
  esac
}

set_env_tag() {
  local tag="$1" tmp mode
  tmp="$(mktemp "${ENV_FILE}.XXXXXX")"
  if ! awk -v tag="${tag}" '
    /^IMAGE_TAG=/ {
      if (!done) {
        print "IMAGE_TAG=" tag
        done=1
      }
      next
    }
    { print }
    END {
      if (!done) {
        print "IMAGE_TAG=" tag
      }
    }
  ' "${ENV_FILE}" > "${tmp}"; then
    rm -f "${tmp}"
    fail "Failed to rewrite ${ENV_FILE}"
  fi

  if mode="$(stat -c '%a' "${ENV_FILE}" 2>/dev/null)"; then
    chmod "${mode}" "${tmp}" 2>/dev/null || true
  elif mode="$(stat -f '%Lp' "${ENV_FILE}" 2>/dev/null)"; then
    chmod "${mode}" "${tmp}" 2>/dev/null || true
  fi
  mv "${tmp}" "${ENV_FILE}"
}

service_image() {
  compose config 2>/dev/null | awk -v svc="$1" '
    $0 == "  " svc ":" { in_service=1; next }
    in_service && $0 ~ /^  [A-Za-z0-9._-]+:$/ { in_service=0 }
    in_service && $0 ~ /^    image:[[:space:]]*/ {
      line=$0
      sub(/^    image:[[:space:]]*/, "", line)
      print line
      exit
    }
  '
}

image_tag() {
  local image="$1" base
  base="${image##*/}"
  if [[ "${base}" == *:* ]]; then
    printf '%s' "${base##*:}"
  fi
}

image_repo() {
  local image="$1" base tag
  base="${image##*/}"
  [[ "${base}" == *:* ]] || return 1
  tag="${base##*:}"
  printf '%s' "${image%:${tag}}"
}

env_image_tag() {
  local tag
  tag="$(dotenv_value IMAGE_TAG || true)"
  [[ "${tag}" != "latest" ]] || tag=""
  printf '%s' "${tag}"
}

current_deployed_tag() {
  local container_id image tag
  container_id="$(compose ps -q dms-app 2>/dev/null | head -n 1 || true)"
  if [[ -n "${container_id}" ]]; then
    image="$(docker inspect --format '{{.Config.Image}}' "${container_id}" 2>/dev/null || true)"
    tag="$(image_tag "${image}")"
  fi
  if [[ -z "${tag:-}" ]]; then
    tag="$(env_image_tag)"
  fi
  [[ "${tag}" != "latest" ]] || tag=""
  printf '%s' "${tag}"
}

verify() {
  local deadline=$((SECONDS + 90)) base code
  base="${PUBLIC_URL%/}/"

  until compose exec -T dms-app wget -qO- http://127.0.0.1:8080/actuator/health/readiness 2>/dev/null | grep -q '"status":"UP"'; do
    (( SECONDS < deadline )) || { echo "dms-app readiness check failed" >&2; return 1; }
    sleep 1
  done

  until curl -fsS --max-time 5 -o /dev/null "${base}" 2>/dev/null; do
    (( SECONDS < deadline )) || { echo "Public URL check failed: ${base}" >&2; return 1; }
    sleep 1
  done

  while :; do
    code="$(curl -sS --max-time 5 -o /dev/null -w '%{http_code}' "${base}favicon.ico" 2>/dev/null || true)"
    [[ "${code}" == "200" ]] && break
    (( SECONDS < deadline )) || { echo "favicon check failed: ${base}favicon.ico returned ${code:-no response}" >&2; return 1; }
    sleep 1
  done

  echo "Release ${TAG} is serving ${base}"
}

rollback() {
  local prev="$1"
  validate_tag "${prev}"
  echo "Rolling back to ${prev}" >&2
  TAG="${prev}"
  set_env_tag "${TAG}"
  compose up -d --no-build dms-app dms-web
  verify
}

validate_loaded_images() {
  local service image missing=0
  for service in dms-app dms-web; do
    image="$(service_image "${service}" || true)"
    if [[ -z "${image}" ]]; then
      echo "Cannot resolve image for service ${service}; run docker compose config for details" >&2
      missing=1
    elif ! docker image inspect "${image}" >/dev/null 2>&1; then
      echo "Missing local image ${image}; run make docker-load or docker load first" >&2
      missing=1
    fi
  done
  return "${missing}"
}

prepare_images() {
  case "${RELEASE_MODE}" in
    build)
      echo "Building images for tag ${TAG} before the downtime window..." >&2
      compose build dms-app dms-web
      ;;
    pull)
      echo "Pulling images for tag ${TAG} before the downtime window..." >&2
      compose pull dms-app dms-web
      ;;
    load)
      echo "Checking locally loaded images for tag ${TAG}..." >&2
      validate_loaded_images
      ;;
  esac
}

reencrypt_demo_pii() {
  if [[ "${SKIP_DEMO_PII_REENCRYPT:-0}" == "1" ]]; then
    echo "Skipping demo PII re-encryption (SKIP_DEMO_PII_REENCRYPT=1)" >&2
    return 0
  fi
  local script="${ROOT_DIR}/scripts/reencrypt-demo-pii.py" mysql_container
  [[ -f "${script}" ]] || fail "Missing ${script}"
  command -v python3 >/dev/null 2>&1 || fail "Need python3 for demo PII re-encryption"
  python3 -c 'import cryptography' >/dev/null 2>&1 \
    || fail "Need python3 cryptography module for demo PII re-encryption"
  mysql_container="$(compose ps -q mysql 2>/dev/null | head -n 1 || true)"
  [[ -n "${mysql_container}" ]] || fail "MySQL container is not running; start mysql before release"
  echo "Re-encrypting demo seed PII with current environment keys..." >&2
  ENV_FILE="${ENV_FILE}" MYSQL_CONTAINER="${mysql_container}" COMPOSE_FILE="${COMPOSE_FILE}" \
    python3 "${script}"
}

cleanup_old_images() {
  local service image repo
  for service in dms-app dms-web; do
    image="$(service_image "${service}" || true)"
    repo="$(image_repo "${image}" 2>/dev/null || true)"
    [[ -n "${repo}" ]] || continue
    docker image ls --format '{{.Tag}}' "${repo}" 2>/dev/null \
      | grep -Ev '^(<none>|latest)$' \
      | tail -n +4 \
      | while read -r old_tag; do
          docker rmi "${repo}:${old_tag}" >/dev/null 2>&1 || true
        done
  done
}

action="release"
if [[ "${1:-}" == "--rollback" ]]; then
  action="rollback"
  shift
fi

if [[ "${action}" == "rollback" ]]; then
  (( $# <= 1 )) || { usage; exit 1; }
  previous="${1:-}"
  if [[ -z "${previous}" && -f "${ROLLBACK_FILE}" ]]; then
    previous="$(cat "${ROLLBACK_FILE}")"
  fi
  [[ -n "${previous}" ]] || fail "No previous release tag to roll back to"
  validate_tag "${previous}"
  check_prerequisites
  rollback "${previous}"
  echo "Rollback to ${previous} finished"
  exit 0
fi

(( $# == 1 )) || { usage; exit 1; }
TAG="$1"
validate_tag "${TAG}"
validate_release_mode
check_prerequisites

previous_tag="$(current_deployed_tag)"
prepare_images
reencrypt_demo_pii

start_ts="$(date +%s)"
set_env_tag "${TAG}"
compose up -d --no-build dms-app dms-web
if ! verify; then
  echo "Verification failed for ${TAG}" >&2
  if [[ -n "${previous_tag}" && "${previous_tag}" != "${TAG}" ]]; then
    echo "Automatically rolling back to ${previous_tag}" >&2
    rollback "${previous_tag}"
    echo "Automatic rollback to ${previous_tag} finished" >&2
  else
    echo "No previous stable tag is available for automatic rollback" >&2
  fi
  exit 1
fi
end_ts="$(date +%s)"

if [[ -n "${previous_tag}" && "${previous_tag}" != "${TAG}" ]]; then
  printf '%s\n' "${previous_tag}" > "${ROLLBACK_FILE}"
fi
cleanup_old_images

echo "Switch finished in $((end_ts - start_ts))s; rollback tag: ${previous_tag:-none}"
