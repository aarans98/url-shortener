#!/usr/bin/env bash
set -euo pipefail

BROKER="${KAFKA_INTERNAL_BOOTSTRAP:-kafka:29092}"
BIN=/opt/kafka/bin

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

assert_topic() {
  local topic="$1" partitions="$2" retention_ms="$3"
  local describe configs

  describe="$(kafka kafka-topics.sh --describe --topic "$topic")" \
    || fail "$topic: describe failed (is kafka-init finished?)"
  grep -q "PartitionCount: ${partitions}" <<<"$describe" \
    || fail "$topic: expected PartitionCount ${partitions}"
  grep -q "ReplicationFactor: 1" <<<"$describe" \
    || fail "$topic: expected ReplicationFactor 1"
  pass "$topic partitions=${partitions} replication-factor=1"

  configs="$(kafka kafka-configs.sh --entity-type topics --entity-name "$topic" --describe)" \
    || fail "$topic: config describe failed"
  grep -q "retention.ms=${retention_ms}" <<<"$configs" \
    || fail "$topic: expected retention.ms=${retention_ms}"
  pass "$topic retention.ms=${retention_ms}"
}

assert_topic url-events 3 604800000
assert_topic url-events.dlq 3 2592000000
