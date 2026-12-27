# Plan 05: Analytics Worker

Status: Not started | Depends on: 01, 02, 04 | Blocks: 06, 09

## Goal

Consume `url-events`, validate each event, insert raw rows, and route failures
to the DLQ.

## Location

- Module `backend/analytics-workers`, with its own `build.gradle` and `Dockerfile`.
- Listed in `backend/settings.gradle`. Depends on `backend/shared-events`.
- Builds alone with `./gradlew :analytics-workers:build`.
- Runs as its own container. It never runs inside the API process.

## Behavior

- Consumer group reads `url-events` in batches.
- Each event is checked with the plan 01 validator.
- Invalid event: send to `url-events.dlq` at once. No retry.
- Valid batch: one `INSERT ... ON CONFLICT (event_date, event_id) DO NOTHING`.
- A `link_created` event also upserts `analytics_links`.
- Analytics DB down: retry with backoff. After retries run out, send the batch to the DLQ.
- Commit the Kafka offset only after the DB commit.

## Steps

- [ ] Create the module: `settings.gradle` include, `build.gradle`, `Dockerfile`.
- [ ] Add worker entry point and consumer config from `ANALYTICS_KAFKA_*`.
- [ ] Add HikariCP pool and analytics DB factory, modeled on the API's `DBFactory`.
  Build it at startup, call `AnalyticsDatabase.bootstrap()` (migrations and retention
  from plan 04), and close the pool on shutdown.
- [ ] Add batch reader that validates and splits valid from invalid events.
- [ ] Add repository that writes raw rows and `analytics_links`.
- [ ] Add DLQ producer. Each DLQ record carries a `reason`.
- [ ] Add retry with backoff for DB errors. Limit retries by config.
- [ ] Commit offsets after the DB commit only.
- [ ] Emit `analytics_worker_inserted_total`, `analytics_worker_conflicts_total`,
  and `analytics_dlq_total{reason}` through `InstrumentationService`.
- [ ] Test: the same batch delivered twice inserts rows once.
- [ ] Test: crash after DB commit and before offset commit. Replay adds no rows.
- [ ] Test: invalid event goes to the DLQ with no retry.
- [ ] Test: DB outage routes the batch to the DLQ after retries.

## Tests

Unit tests (mocked Kafka producer, DB repository, and clock; no real I/O):

- Invalid event: goes to the DLQ with a `reason`, with no retry attempt.
- Ordering: the offset is committed only after the DB commit (mock call order).

Integration tests (real Postgres and Kafka containers):

- Duplicate delivery: the same batch delivered twice inserts rows once.
- Crash between DB commit and offset commit: replay adds zero rows.
- DB outage: retries follow backoff, then the batch goes to the DLQ.

## Done when

Replaying a committed batch adds zero rows. Every input event ends up either
in `analytics_events` or in the DLQ, never lost silently. Every test above passes.
