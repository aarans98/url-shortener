#!/usr/bin/env bash
#
# Generates realistic traffic against a running URL Shortener API so the local
# Prometheus/Grafana stack has data to display.
#
# Usage:
#   scripts/simulate-traffic.sh [options]
#
# Run with --help for all options and environment variables.
set -euo pipefail

BASE_URL="http://localhost:8080"
ITERATIONS=100
CONCURRENCY=5
GENERATE=5
FAILURES=10
FORCE_CACHE_MISS=false
CHECK_METRICS=false
USERNAME="${BASIC_AUTH_USERNAME:-admin}"
PASSWORD="${BASIC_AUTH_PASSWORD:-admin}"
DESTINATION="${SMOKE_DESTINATION:-https://example.com/simulate-traffic}"
REDIS_HOST="${REDIS_HOST:-localhost}"
REDIS_PORT="${REDIS_PORT:-6379}"

TOTAL_REQUESTS=0
WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT

usage() {
  cat <<'EOF'
Usage: scripts/simulate-traffic.sh [options]

Options:
  --base-url URL       API base URL (default: http://localhost:8080)
  --iterations N       Redirect hits per generated link (default: 100)
  --concurrency N      Parallel redirect requests (default: 5)
  --generate N         Number of valid links to create (default: 5)
  --failures N         Number of each failure scenario to send (default: 10)
  --force-cache-miss   Delete the Redis key for the first link before hitting it
  --check-metrics      Assert that expected metric families exist on /metrics
  --help               Show help

Environment:
  BASIC_AUTH_USERNAME  default: admin
  BASIC_AUTH_PASSWORD  default: admin
  SMOKE_DESTINATION    default: https://example.com/simulate-traffic
  REDIS_HOST           default: localhost (for --force-cache-miss)
  REDIS_PORT           default: 6379
EOF
}

fail() {
  printf 'FAIL - %s\n' "$*" >&2
  exit 1
}

warn() {
  printf 'warn - %s\n' "$*" >&2
}

require_positive() {
  case "$2" in
    ''|*[!0-9]*) fail "$1 must be a positive integer" ;;
  esac
  [ "$2" -gt 0 ] || fail "$1 must be greater than zero"
}

while [ $# -gt 0 ]; do
  case "$1" in
    --base-url)
      BASE_URL="${2:?--base-url needs a value}"
      shift 2
      ;;
    --iterations)
      ITERATIONS="${2:?--iterations needs a value}"
      shift 2
      ;;
    --concurrency)
      CONCURRENCY="${2:?--concurrency needs a value}"
      shift 2
      ;;
    --generate)
      GENERATE="${2:?--generate needs a value}"
      shift 2
      ;;
    --failures)
      FAILURES="${2:?--failures needs a value}"
      shift 2
      ;;
    --force-cache-miss)
      FORCE_CACHE_MISS=true
      shift
      ;;
    --check-metrics)
      CHECK_METRICS=true
      shift
      ;;
    --help|-h)
      usage
      exit 0
      ;;
    *)
      fail "unknown option: $1 (try --help)"
      ;;
  esac
done

BASE_URL="${BASE_URL%/}"
require_positive --iterations "$ITERATIONS"
require_positive --concurrency "$CONCURRENCY"
require_positive --generate "$GENERATE"
case "$FAILURES" in
  ''|*[!0-9]*) fail "--failures must be a non-negative integer" ;;
esac

count_status() {
  printf '%s\n' "$1" >> "$WORK_DIR/status.$1"
}

# hit EXPECTED LABEL CURL_ARGS... - sends one request and asserts the status.
hit() {
  local expected="$1"
  local label="$2"
  shift 2
  local status
  status="$(curl -sS -o /dev/null -w '%{http_code}' "$@")" || fail "$label request failed"
  TOTAL_REQUESTS=$((TOTAL_REQUESTS + 1))
  count_status "$status"
  [ "$status" = "$expected" ] || fail "$label returned HTTP $status (expected $expected)"
}

printf 'Simulating traffic against %s\n' "$BASE_URL"

# 1. Validate that the API is up.
hit 200 "health" "$BASE_URL/health"

# 2. Failure scenarios: auth, invalid URL, and a missing mandatory field.
for ((i = 0; i < FAILURES; i++)); do
  hit 401 "unauthenticated generate" -X POST -H 'Content-Type: application/json' \
    -d "{\"url\":\"$DESTINATION\"}" "$BASE_URL/v1/generate"
  hit 400 "invalid url" -u "$USERNAME:$PASSWORD" -X POST \
    -H 'Content-Type: application/json' -d '{"url":"not-a-url"}' \
    "$BASE_URL/v1/generate"
  hit 400 "missing field" -u "$USERNAME:$PASSWORD" -X POST \
    -H 'Content-Type: application/json' -d '{}' "$BASE_URL/v1/generate"
done

# 3. Create a small number of real links.
printf 'Creating %s short link(s)...\n' "$GENERATE"
short_urls=()
for ((i = 0; i < GENERATE; i++)); do
  response="$(curl -sS -f -u "$USERNAME:$PASSWORD" -X POST \
    -H 'Content-Type: application/json' \
    -d "{\"url\":\"$DESTINATION?link=$i\"}" "$BASE_URL/v1/generate")" \
    || fail "generate request failed"
  TOTAL_REQUESTS=$((TOTAL_REQUESTS + 1))
  count_status 200
  short_url="$(printf '%s' "$response" \
    | sed -n 's/.*"short_url"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p')"
  [ -n "$short_url" ] || fail "generate response has no short_url: $response"
  short_urls+=("$short_url")
done

# 4. Optionally delete the cached value for the first link to force a real miss.
if [ "$FORCE_CACHE_MISS" = true ]; then
  code="${short_urls[0]##*/}"
  if command -v redis-cli >/dev/null 2>&1; then
    if redis-cli -h "$REDIS_HOST" -p "$REDIS_PORT" DEL "url:$code" >/dev/null 2>&1; then
      printf 'Deleted cache key url:%s to force a miss\n' "$code"
    else
      warn "could not delete url:$code; skipping forced cache miss"
    fi
  else
    warn "redis-cli not found; skipping forced cache miss"
  fi
fi

# 5. Hit the valid links with bounded parallelism.
printf 'Sending %s redirect hit(s) across %s link(s) with concurrency %s...\n' \
  "$ITERATIONS" "${#short_urls[@]}" "$CONCURRENCY"
redirect_status="$WORK_DIR/redirect_status"
: > "$redirect_status"
running=0
for ((i = 0; i < ITERATIONS; i++)); do
  url="${short_urls[$((i % ${#short_urls[@]}))]}"
  (
    status="$(curl -sS -o /dev/null -w '%{http_code}' "$url")" || status="000"
    printf '%s\n' "$status" >> "$redirect_status"
  ) &
  running=$((running + 1))
  if [ "$running" -ge "$CONCURRENCY" ]; then
    wait -n || true
    running=$((running - 1))
  fi
done
wait
while IFS= read -r status; do
  TOTAL_REQUESTS=$((TOTAL_REQUESTS + 1))
  count_status "$status"
  [ "$status" = "302" ] || fail "redirect returned HTTP $status (expected 302)"
done < "$redirect_status"

# 6. Unknown short codes and unknown routes populate 404 metrics and misses.
for ((i = 0; i < FAILURES; i++)); do
  unknown="z$(printf '%05d' $((RANDOM % 100000)))"
  hit 404 "unknown short code" "$BASE_URL/$unknown"
  hit 404 "unknown route" "$BASE_URL/v1/does-not-exist"
done

# 7. Optionally assert that the expected metric families are exported.
if [ "$CHECK_METRICS" = true ]; then
  metrics="$(curl -fsS "$BASE_URL/metrics")" || fail "/metrics request failed"
  TOTAL_REQUESTS=$((TOTAL_REQUESTS + 1))
  count_status 200
  for family in \
    http_server_requests_total \
    http_server_request_duration_seconds_bucket \
    http_server_failures_total \
    urlshortener_cache_requests_total \
    hikaricp_connections_active; do
    case "$metrics" in
      *"$family"*) ;;
      *) fail "/metrics is missing $family" ;;
    esac
  done
  printf 'ok - /metrics exposes the expected metric families\n'
fi

# 8. Summary.
printf '\nSummary\n'
printf '  requests sent: %s\n' "$TOTAL_REQUESTS"
for file in "$WORK_DIR"/status.*; do
  [ -e "$file" ] || continue
  code="${file##*/status.}"
  lines="$(wc -l < "$file" | tr -d ' ')"
  printf '  HTTP %s: %s\n' "$code" "$lines"
done
printf '\n  Metrics:    %s/metrics\n' "$BASE_URL"
printf '  Prometheus: http://localhost:9090\n'
printf '  Grafana:    http://localhost:%s\n' "${GRAFANA_PORT:-3001}"
printf '\nTraffic simulation complete.\n'
