# Plan 04: Analytics DB Schema

Status: Not started | Depends on: 01 | Blocks: 05, 06, 07

## Goal

Create the tables for the separate analytics Postgres. The main DB does not change.

## Location and ownership

- Migrations live in `backend/analytics-workers` (the worker owns the schema).
- The API (plan 07) reads these tables and does not run migrations on them.
- The analytics DB is a separate Postgres. Its migrations never touch the main DB.

## Tables

| Table | Key | Content |
| --- | --- | --- |
| `analytics_events` | PK `(event_date, event_id)`, partitioned by `event_date` | One row per event. Raw. |
| `analytics_links` | PK `short_code` | Owner, destination host, created time. From `link_created`. |
| `daily_link_stats` | PK `(stat_date, short_code)` | Clicks, unique visitors, `last_clicked_at`. |
| `daily_dim_stats` | PK `(stat_date, short_code, dim, value)` | Clicks by `device_type`, `os_type`, `browser`. |
| `daily_business_stats` | PK `stat_date` | Redirects, not-found hits, links created. |

- No foreign keys. Events can outlive a link row, and the tables sit in one DB
  only by convention. Joins use `short_code`.
- `analytics_events` columns follow the event contract in plan 01, plus
  `ingested_at` and `event_type` as text.

## Partitions

- One partition per UTC day.
- A maintenance step creates partitions 7 days ahead.
- A DEFAULT partition catches strays. Its row count feeds an alert in plan 09.
- Partitions older than `ANALYTICS_RAW_RETENTION_DAYS` (default 90) are dropped.
  No export.

## Steps

- [ ] Add migration files for the five tables under the analytics DB migration folder.
- [ ] Add config keys `ANALYTICS_DB_URL` and `ANALYTICS_RAW_RETENTION_DAYS`.
  The DB URL comes from the environment only.
- [ ] Add Testcontainers (Postgres module) test dependency to `analytics-workers/build.gradle`.
- [ ] Add partition maintenance: create 7 days ahead, drop older than retention.
- [ ] Test on a real Postgres container, not H2.
- [ ] Test: insert the same `(event_date, event_id)` twice. The second insert is a no-op
  with `ON CONFLICT DO NOTHING`.
- [ ] Test: a row whose date has no partition lands in DEFAULT.

## Tests

All tests in this plan are integration tests. They run against a real Postgres
container (Testcontainers). No mocks and no H2, because the behavior depends on
Postgres partitions, `ON CONFLICT`, and DEFAULT rules.

- Migration: runs on an empty analytics DB, and a second run is a no-op.
- Idempotency: a duplicate `(event_date, event_id)` insert keeps one row.
- DEFAULT partition: a row with no matching partition lands in DEFAULT.
- Retention: a partition older than retention is dropped, and a newer one is kept.
- Maintenance: partitions exist for today through +7 days.

## Done when

Migrations run on an empty analytics DB. Partition maintenance creates and drops
partitions as configured. The main DB migrations are unchanged. Every test above passes.
