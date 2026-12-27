# Plan 06: Daily Derive Job

Status: Not started | Depends on: 04, 05 | Blocks: 07, 08, 09

## Goal

Build the daily aggregate tables from raw rows. One job, one schedule, safe to rerun.

## Location

- Lives in `backend/analytics-workers`, same container as the consumer (RFC §8).

## Schedule and lock

- Runs at `ANALYTICS_DERIVE_AT_UTC` (default `00:30`).
- Takes a Postgres advisory lock named `derive`. If another instance holds it, skip.
- Rebuilds the dates in `ANALYTICS_DERIVE_LOOKBACK_DAYS` (default 2): D-1 and D-2.
  D-2 picks up late events.

## Per date

- BEGIN.
- DELETE aggregate rows for the date.
- INSERT aggregates from that date's raw chunk.
- COMMIT.
- A date with no events writes zero rows.

## Aggregates

- `daily_link_stats`: clicks, unique visitors by `visitor_hash`, `last_clicked_at`.
- `daily_dim_stats`: clicks per `device_type`, `os_type`, `browser`.
- `daily_business_stats`: redirects, not-found hits, links created.
- Unique visitors are stored per day only. Never sum them across days.

## Steps

- [ ] Add scheduler and advisory lock.
- [ ] Add per-date delete-and-insert in one transaction.
- [ ] Add the three aggregate queries against the raw chunk for the date.
- [ ] Set `analytics_derive_last_success_timestamp` after a full run.
- [ ] Count failures in `analytics_derive_failures_total`. Retry on the next run.
- [ ] Test: rerun on the same date gives identical rows.
- [ ] Test: a second instance skips while the lock is held.
- [ ] Test: an event for D-2 that arrives late is counted on the next run.
- [ ] Test: an empty date writes zero rows and does not fail.

## Tests

All tests in this plan are integration tests against a real TimescaleDB container.
The advisory lock and the SQL aggregates cannot be checked with mocks.

- Rerun: the same date gives identical rows.
- Lock: a second instance skips while the lock is held, and writes nothing.
- Late event: an event for D-2 that arrives late is counted on the next run.
- Empty date: zero rows, no error, and the last-success timestamp is set.
- Unique visitors: one visitor on two days counts once per day and is not summed.

## Done when

Delete one date's aggregates, rerun the job, and get back the same rows.
The lock keeps two instances from running at once. Every test above passes.
