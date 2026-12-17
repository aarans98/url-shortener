#!/usr/bin/env bash
#
# End-to-end smoke test for a running URL Shortener API.
#
# Usage:
#   scripts/smoke-test.sh [base-url]
#
# Environment:
#   BASIC_AUTH_USERNAME  API username (default: admin)
#   BASIC_AUTH_PASSWORD  API password (default: admin)
#   SMOKE_DESTINATION    Destination URL to shorten (default: example.com)
set -euo pipefail

BASE_URL="${1:-${BASE_URL:-http://localhost:8080}}"
BASE_URL="${BASE_URL%/}"
USERNAME="${BASIC_AUTH_USERNAME:-admin}"
PASSWORD="${BASIC_AUTH_PASSWORD:-admin}"
DESTINATION="${SMOKE_DESTINATION:-https://example.com/smoke-test?source=ci}"

WORK_DIR="$(mktemp -d)"
HEADERS_FILE="$WORK_DIR/headers"
trap 'rm -rf "$WORK_DIR"' EXIT

pass() {
  printf 'ok - %s\n' "$*"
}

fail() {
  printf 'FAIL - %s\n' "$*" >&2
  exit 1
}

http_status() {
  curl -sS -o /dev/null -w '%{http_code}' "$@"
}

printf 'Smoke testing %s\n' "$BASE_URL"

# 1. Health endpoint responds.
status="$(http_status "$BASE_URL/health")" || fail "health request failed"
[ "$status" = "200" ] || fail "health returned HTTP $status"
pass "health returned 200"

# 2. Write endpoint rejects unauthenticated requests.
status="$(http_status -X POST -H 'Content-Type: application/json' \
  -d "{\"url\":\"$DESTINATION\"}" "$BASE_URL/v1/generate")" \
  || fail "unauthenticated generate request failed"
[ "$status" = "401" ] || fail "generate without auth returned HTTP $status"
pass "generate requires Basic auth"

# 3. Invalid URLs are rejected.
status="$(http_status -u "$USERNAME:$PASSWORD" -X POST \
  -H 'Content-Type: application/json' -d '{"url":"not-a-url"}' \
  "$BASE_URL/v1/generate")" \
  || fail "invalid-url generate request failed"
[ "$status" = "400" ] || fail "invalid url returned HTTP $status"
pass "invalid url returned 400"

# 4. Generate a short URL.
response="$(curl -sS -f -u "$USERNAME:$PASSWORD" -X POST \
  -H 'Content-Type: application/json' -d "{\"url\":\"$DESTINATION\"}" \
  "$BASE_URL/v1/generate")" \
  || fail "generate request failed"
short_url="$(printf '%s' "$response" | sed -n 's/.*"short_url"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p')"
[ -n "$short_url" ] || fail "response has no short_url: $response"
case "$short_url" in
  "$BASE_URL"/*) ;;
  *) fail "short_url $short_url is not under $BASE_URL" ;;
esac
pass "generated $short_url"

# 5. The short URL redirects to the original destination.
status="$(curl -sS -o /dev/null -D "$HEADERS_FILE" -w '%{http_code}' "$short_url")" \
  || fail "redirect request failed"
[ "$status" = "302" ] || fail "short url returned HTTP $status"
location="$(awk 'tolower($1) == "location:" { sub(/\r$/, "", $2); print $2 }' "$HEADERS_FILE" | tail -n 1)"
[ "$location" = "$DESTINATION" ] || fail "Location is '$location', expected '$DESTINATION'"
pass "short url redirected to the original destination"

# 6. Unknown codes return 404.
unknown="z$(printf '%05d' $((RANDOM % 100000)))"
status="$(http_status "$BASE_URL/$unknown")" || fail "unknown-code request failed"
[ "$status" = "404" ] || fail "unknown code returned HTTP $status"
pass "unknown code returned 404"

# 7. Prometheus metrics are exposed.
metrics="$(curl -fsS "$BASE_URL/metrics")" || fail "metrics request failed"
case "$metrics" in
  *http_server_requests_total*) ;;
  *) fail "/metrics is missing http_server_requests_total" ;;
esac
pass "/metrics exposes Prometheus metrics"

# 8. Request ID is returned for debugging/correlation.
request_id_headers="$WORK_DIR/reqid.headers"
status="$(curl -sS -o /dev/null -D "$request_id_headers" -w '%{http_code}' "$BASE_URL/health")" || fail "request-id check failed"
[ "$status" = "200" ] || fail "health for request-id check returned HTTP $status"
req_id="$(awk 'tolower($1) == "x-request-id:" { sub(/\r$/, "", $2); print $2 }' "$request_id_headers" | tail -n 1)"
[ -n "$req_id" ] || fail "X-Request-Id header missing"
pass "responses include X-Request-Id"

# 9. Custom code, custom expiry, and both combined. Codes carry a per-run
#    suffix so reruns do not collide.
expect_error() {
  local label="$1" expected_status="$2" expected_entity="$3" body="$4"
  local out="$WORK_DIR/error.json" status
  status="$(curl -sS -o "$out" -w '%{http_code}' -u "$USERNAME:$PASSWORD" \
    -X POST -H 'Content-Type: application/json' -d "$body" \
    "$BASE_URL/v1/generate")" || fail "$label request failed"
  [ "$status" = "$expected_status" ] || fail "$label returned HTTP $status, expected $expected_status"
  grep -Eq "\"entity\"[[:space:]]*:[[:space:]]*\"$expected_entity\"" "$out" \
    || fail "$label error entity is not $expected_entity: $(cat "$out")"
  pass "$label returned $expected_status ($expected_entity)"
}

generate_short_url() {
  local response
  response="$(curl -sS -f -u "$USERNAME:$PASSWORD" -X POST \
    -H 'Content-Type: application/json' -d "$1" "$BASE_URL/v1/generate")" \
    || return 1
  printf '%s' "$response" | sed -n 's/.*"short_url"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p'
}

RUN_ID="$(date +%s)$((RANDOM % 1000))"
CUSTOM_CODE="smoke-$RUN_ID"
BOTH_CODE="smoke-both-$RUN_ID"
FUTURE_EXPIRY="$(( $(date +%s) + 86400 ))"

custom_short="$(generate_short_url "{\"url\":\"$DESTINATION\",\"custom_code\":\"$CUSTOM_CODE\"}")" \
  || fail "custom code generate request failed"
case "$custom_short" in
  */"$CUSTOM_CODE") ;;
  *) fail "custom short_url $custom_short does not end with $CUSTOM_CODE" ;;
esac
pass "generated custom code link $custom_short"

status="$(http_status "$custom_short")" || fail "custom code redirect request failed"
[ "$status" = "302" ] || fail "custom code short url returned HTTP $status"
pass "custom code link redirects"

expect_error "duplicate custom code" 409 short_code \
  "{\"url\":\"$DESTINATION\",\"custom_code\":\"$CUSTOM_CODE\"}"

expiry_short="$(generate_short_url "{\"url\":\"$DESTINATION\",\"expires_at\":$FUTURE_EXPIRY}")" \
  || fail "custom expiry generate request failed"
pass "generated custom expiry link $expiry_short"

status="$(http_status "$expiry_short")" || fail "custom expiry redirect request failed"
[ "$status" = "302" ] || fail "custom expiry short url returned HTTP $status"
pass "custom expiry link redirects"

both_short="$(generate_short_url "{\"url\":\"$DESTINATION\",\"custom_code\":\"$BOTH_CODE\",\"expires_at\":$FUTURE_EXPIRY}")" \
  || fail "combined generate request failed"
case "$both_short" in
  */"$BOTH_CODE") ;;
  *) fail "combined short_url $both_short does not end with $BOTH_CODE" ;;
esac
pass "generated combined link $both_short"

expect_error "custom code with spaces" 400 short_code \
  "{\"url\":\"$DESTINATION\",\"custom_code\":\"bad code!\"}"
expect_error "reserved custom code" 400 short_code \
  "{\"url\":\"$DESTINATION\",\"custom_code\":\"health\"}"
expect_error "past expiry" 400 expires_at \
  "{\"url\":\"$DESTINATION\",\"expires_at\":$(( $(date +%s) - 60 ))}"
expect_error "expiry over 30 days" 400 expires_at \
  "{\"url\":\"$DESTINATION\",\"expires_at\":$(( $(date +%s) + 31 * 86400 ))}"

printf 'Smoke test passed.\n'
