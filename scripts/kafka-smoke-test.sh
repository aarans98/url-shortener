#!/usr/bin/env bash
set -euo pipefail

BROKER="${KAFKA_INTERNAL_BOOTSTRAP:-kafka:29092}"
BIN=/opt/kafka/bin
TOPIC=url-events
DLQ_TOPIC=url-events.dlq
PAYLOAD="smoke-$(date +%s)-$$"

fail() {
  printf 'not ok - %s\n' "$*" >&2
  exit 1
}

pass() {
  printf 'ok - %s\n' "$*"
}

kafka() {
  docker-compose exec -T kafka "$BIN/$1" --bootstrap-server "$BROKER" "${@:2}"
}

printf '%s\n' "$PAYLOAD" | docker-compose exec -T kafka "$BIN/kafka-console-producer.sh" \
  --bootstrap-server "$BROKER" \
  --topic "$TOPIC" \
  --producer-property acks=all \
  --producer-property enable.idempotence=true \
  || fail "produce to $TOPIC failed"
pass "produced one message to $TOPIC"

received="$(kafka kafka-console-consumer.sh \
  --topic "$TOPIC" \
  --group "smoke-$PAYLOAD" \
  --from-beginning \
  --timeout-ms 15000 2>/dev/null || true)"
grep -qx "$PAYLOAD" <<<"$received" || fail "message did not round-trip through $TOPIC"
pass "consumed the same message from $TOPIC"

kafka kafka-topics.sh --list | grep -qx "$DLQ_TOPIC" || fail "$DLQ_TOPIC does not exist"
pass "$DLQ_TOPIC exists"
