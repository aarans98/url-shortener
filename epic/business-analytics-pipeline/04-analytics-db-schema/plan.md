# Plan 04: Analytics DB Schema

Status: Done | Depends on: 01 | Blocks: 05, 06, 07

## Goal

Create the tables for the separate analytics Postgres, with TimescaleDB for the raw
event table. The main DB does not change.

## Location and ownership

- Migrations live in `backend/analytics-workers` (the worker owns the schema).
- The API (plan 07) reads these tables and does not run migrations on them.
- The analytics DB is a separate Postgres with the TimescaleDB extension. Its
  migrations never touch the main DB.
- The server must preload the extension: `shared_preload_libraries = 'timescaledb'`.
  The official TimescaleDB image sets this.

## Tables

| Table | Key | Content |
| --- | --- | --- |
| `analytics_events` | PK `(event_date, event_id)`, hypertable on `event_date` | One row per event. Raw. |
| `analytics_links` | PK `short_code` | Owner, destination host, created time. From `link_created`. |
| `daily_link_stats` | PK `(stat_date, short_code)` | Clicks, unique visitors, `last_clicked_at`. |
| `daily_dim_stats` | PK `(stat_date, short_code, dim, value)` | Clicks by `device_type`, `os_type`, `browser`. |
| `daily_business_stats` | PK `stat_date` | Redirects, not-found hits, links created. |

- No foreign keys. Events can outlive a link row, and the tables sit in one DB
  only by convention. Joins use `short_code`.
- `analytics_events` columns follow the event contract in plan 01, plus
  `ingested_at` and `event_type` as text.

## Hypertable and retention

- `analytics_events` is a TimescaleDB hypertable partitioned on `event_date`,
  with a 1-day chunk interval (one chunk per UTC day).
- Chunks are created on demand. No lookahead job is needed.
- A Timescale retention policy drops chunks older than `ANALYTICS_RAW_RETENTION_DAYS`
  (default 90). No export.
- No DEFAULT partition. A row for a new date gets its own chunk.

## Steps

- [x] Add migration files for the five tables under the analytics DB migration folder.
- [x] Add migration: `CREATE EXTENSION IF NOT EXISTS timescaledb`, then
  `create_hypertable('analytics_events', 'event_date', chunk_time_interval => INTERVAL '1 day')`.
  It runs before any insert.
- [ ] Apply the retention policy from `ANALYTICS_RAW_RETENTION_DAYS` at startup.
  Update it if the value changes. (`AnalyticsDatabase.bootstrap()` is done and tested;
  the startup call is wired with the worker entry point in plan 05.)
- [x] Add config keys `ANALYTICS_DB_URL` and `ANALYTICS_RAW_RETENTION_DAYS`.
  The DB URL comes from the environment only.
- [x] Add Testcontainers test dependency to `analytics-workers/build.gradle`. Use the
  TimescaleDB image with a pinned tag, as a Postgres substitute:
  `DockerImageName.parse("timescale/timescaledb:<pinned-tag>").asCompatibleSubstituteFor("postgres")`.
- [x] Test on the TimescaleDB container, not H2.
- [x] Test: insert the same `(event_date, event_id)` twice. The second insert is a no-op
  with `ON CONFLICT DO NOTHING`.
- [x] Test: a row for a date with no chunk yet creates its chunk and is stored.

## Tests

All tests in this plan are integration tests. They run against a real TimescaleDB
container (Testcontainers). No mocks and no H2, because the behavior depends on
hypertables, `ON CONFLICT`, and retention.

- Migration: runs on an empty analytics DB, and a second run is a no-op.
  `analytics_events` is a hypertable with 1-day chunks.
- Idempotency: a duplicate `(event_date, event_id)` insert keeps one row.
- Chunks: a row for a new date creates one chunk for that date, with no prior step.
- Retention: run the retention job on demand. A chunk older than retention is dropped,
  and a newer one is kept.

## Done when

Migrations run on an empty analytics DB with TimescaleDB enabled. The raw table is a
hypertable with 1-day chunks and a retention policy. The main DB migrations are
unchanged. Every test above passes.
