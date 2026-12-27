# Plan 02: Kafka Local Setup

Status: Not started | Depends on: — | Blocks: 03, 05

## Goal

Run Kafka locally in KRaft mode with the topics and producer settings the pipeline needs.
Production Kafka is deferred.

## Scope

- Kafka service in `docker-compose.yml`, KRaft combined broker and controller.
- Topic `url-events`: 3 partitions, replication factor 1, 7-day retention.
- Topic `url-events.dlq`: 3 partitions, replication factor 1, 30-day retention.
- Producer: `acks=all`, idempotent.
- Both the API producer (plan 03) and the worker (plan 05) read these keys. Each module has its own config class.
- Config keys: `ANALYTICS_KAFKA_BOOTSTRAP` (local `localhost:9092`),
  `ANALYTICS_KAFKA_TOPIC`, `ANALYTICS_KAFKA_DLQ_TOPIC`, `ANALYTICS_KAFKA_ACKS`,
  `ANALYTICS_KAFKA_SECURITY_PROTOCOL` (local `PLAINTEXT`).

## Steps

- [ ] Add Kafka service to compose with KRaft settings and a healthcheck.
- [ ] Add a topic init step that creates both topics with the settings above.
- [ ] Add config class that reads the `ANALYTICS_KAFKA_*` variables.
  Invalid values fail at startup, like the rest of `AppConfig`.
- [ ] Add the Kafka variables to `.env.example`, without any SASL secret.
- [ ] Smoke test: produce one message to `url-events`, consume it, and confirm
  the DLQ topic exists.

## Notes

- Local replication factor 1 tests the code path, not durability.
- Prod settings are recorded for later: 12 partitions, replication factor 3,
  `min.insync.replicas=2`, `SASL_SSL`. Do not implement them in this plan.
- Secrets for prod come from the secret store, never from `.env.example`.

## Tests

- Smoke test: produce to `url-events`, consume it, and assert the message round-trips.
- Topic check: script asserts partitions, replication factor, and retention match the Scope section.
- Config test: an invalid `ANALYTICS_KAFKA_ACKS` or security protocol fails at startup.

## Done when

`docker compose up` starts Kafka. Both topics show the settings above.
The smoke, topic, and config tests pass.
