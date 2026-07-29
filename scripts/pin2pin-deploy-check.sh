#!/usr/bin/env bash
# 只读上线检查：不重启容器、不写数据库、不上传文件。
set -euo pipefail

base_url="${1:-${PIN2PIN_BASE_URL:-http://127.0.0.1:8080}}"
base_url="${base_url%/}"
curl_bin="${CURL_BIN:-curl}"

failures=0

check_url() {
  local path="$1"
  local expected="$2"
  local status

  if ! status="$($curl_bin --silent --show-error --output /dev/null --write-out '%{http_code}' \
    --connect-timeout 5 --max-time 15 "$base_url$path")"; then
    printf 'FAIL  %s (request error)\n' "$path" >&2
    failures=$((failures + 1))
    return
  fi

  if [[ "$status" =~ $expected ]]; then
    printf 'PASS  %s (HTTP %s)\n' "$path" "$status"
  else
    printf 'FAIL  %s (HTTP %s; expected %s)\n' "$path" "$status" "$expected" >&2
    failures=$((failures + 1))
  fi
}

printf 'Checking Pin2Pin deployment at %s\n' "$base_url"
check_url '/login' '^(200|301|302|303|307|308)$'
check_url '/chip/compare-v2' '^(200|301|302|303|307|308)$'
check_url '/static/pin2pin-v2/index.html' '^200$'

index_html=""
if ! index_html="$($curl_bin --silent --show-error --fail \
  --connect-timeout 5 --max-time 15 \
  "$base_url/static/pin2pin-v2/index.html")"; then
  printf 'FAIL  could not inspect the generated Pin2Pin entry asset\n' >&2
  failures=$((failures + 1))
else
  script_path="$(
    printf '%s' "$index_html" \
      | sed -n 's/.*src="\([^"]*\/pin2pin-ui\.[^"]*\.js\)".*/\1/p' \
      | head -n 1
  )"
  if [[ "$script_path" == /pin2pin-v2/* ]]; then
    script_path="/static$script_path"
  fi
  if [[ "$script_path" == /static/pin2pin-v2/assets/pin2pin-ui.*.js ]]; then
    check_url "$script_path" '^200$'
  else
    printf 'FAIL  generated Pin2Pin entry asset was not found in index.html\n' >&2
    failures=$((failures + 1))
  fi
fi

if command -v docker >/dev/null 2>&1 && [[ -f docker-compose.yml || -f compose.yml || -f compose.yaml ]]; then
  printf '\nContainer state (informational):\n'
  if docker compose ps; then
    :
  else
    printf 'WARN  Could not read Docker Compose state from this host.\n' >&2
  fi
fi

if ((failures > 0)); then
  printf '\nDeployment check failed: %d endpoint(s) unavailable.\n' "$failures" >&2
  exit 1
fi

printf '\nDeployment check passed.\n'
