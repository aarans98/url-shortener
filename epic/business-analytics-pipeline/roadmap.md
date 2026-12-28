# Roadmap: Business Analytics Pipeline

This roadmap tracks one epic: record link events (create, redirect, not found),
store them as raw rows, and show a daily analytics dashboard. Design source:
[RFC-0002](../../docs/system-designs-2.md). Dashboard visual reference:
[sample dashboard](../../docs/preview/sample-dashboard-mockup/index.html).

Redirects and link creation never wait for analytics.

## Goals

- Record one event per link creation, redirect, and not-found hit.
- Store raw events in a separate analytics Postgres. Raw rows are the source of truth.
- Build daily aggregates in one scheduled job. Aggregates can be rebuilt at any time.
- Serve a read-only analytics API, admin only. Admin sees all links.
- Show KPIs, trends, top links, breakdowns, and an hour-by-weekday heatmap.
- Report pipeline health: drops, lag, DLQ, derive freshness.

## Non-goals (this phase)

- Bot detection. Counts include bots and are labeled "raw hits".
- Country and referrer breakdowns.
- Export of raw data before deletion.
- Real-time dashboards. Data is daily.

## Module layout

One root Gradle build under `backend/`. Each module has its own `build.gradle`
and can be built and deployed on its own.

```
backend/
  settings.gradle          includes analytics-workers and shared-events
  build.gradle             url-shortener-api (unchanged)
  analytics-workers/       worker: own build.gradle, own Dockerfile (plans 05, 06)
  shared-events/           event model and validator (plan 01)
```

The root `build.gradle` must not use `allprojects {}` or `subprojects {}` for
API-only plugins or dependencies. Those would leak into the worker.

## Epic folder

All plans live in this folder. Every plan stays under 100 lines and has its own checkboxes.

| # | Plan | Covers | Depends on | Status |
| --- | --- | --- | --- | --- |
| 01 | [Event contract](01-event-contract/plan.md) | Event types, fields, payload rules, schema version | — | Done |
| 02 | [Kafka local setup](02-kafka-local-setup/plan.md) | KRaft compose, `url-events` and DLQ topics, producer config | — | Done |
| 03 | [Publish from handlers](03-publish-from-handlers/plan.md) | Bounded queue, fire-and-forget offer, drop counters | 01, 02 | Done |
| 04 | [Analytics DB schema](04-analytics-db-schema/plan.md) | TimescaleDB hypertable for raw events, links, daily tables, retention | 01 | Done |
| 05 | [Analytics worker](05-analytics-worker/plan.md) | Consume, validate, batch insert, DLQ routing, offsets | 01, 02, 04 | Done |
| 06 | [Daily derive job](06-daily-derive-job/plan.md) | Advisory lock, D-1 and D-2 rebuild, derive metrics | 04, 05 | Done |
| 07 | [Analytics API](07-analytics-api/plan.md) | Read-only endpoints, admin-only scope, error codes | 06 | Done (admin-only scope) |
| 08 | [Dashboard UI](08-dashboard-ui/plan.md) | Filters, KPIs, trend, top links, breakdowns, heatmap | 07 | In progress (browser check pending) |
| 09 | [Observability, tests, docs](09-observability-tests-docs/plan.md) | Metrics, Grafana panels, tests, API docs, preview sync | 03, 05, 06, 07, 08 | In progress |

## Tracking board

- [x] Milestone 1 — Contract and transport agreed (plans 01, 02).
- [x] Milestone 2 — Events flow from handlers into the analytics DB (plans 03, 04, 05).
- [ ] Milestone 3 — Daily aggregates and API return correct numbers (plans 06, 07).
- [ ] Milestone 4 — Dashboard live with admin-only scope (plan 08).
- [ ] Milestone 5 — Metrics, tests, and docs complete (plan 09).
- [ ] Redirect p99 is unchanged with analytics on versus off.
- [x] Replaying one day's raw rows yields identical aggregates.
- [x] Backend test and coverage gate passes.

## Key decisions

| Topic | Decision |
| --- | --- |
| Link key | `short_code`. Never reissued, including after cleanup. |
| Transport | Kafka in KRaft mode. Topic `url-events`, key = `event_id`. |
| Failure policy | Fire and forget for create and redirect. Count drops. Never block the request. |
| Analytics DB | Separate Postgres instance with the TimescaleDB extension. No shared pool with the main DB. |
| Raw store | `analytics_events` is a TimescaleDB hypertable on `event_date`, 1-day chunks. Chunks are created on demand; no DEFAULT partition. |
| Worker location | `backend/analytics-workers`, its own `build.gradle` and Dockerfile. Same root Gradle build as the API. |
| Shared code | `backend/shared-events` holds the event model and validator. The API and the worker both depend on it. |
| Schema owner | The worker owns analytics DB migrations. The API reads only. |
| Test rule | Mock Kafka, HTTP, and clock. Tests of Postgres behavior (hypertable chunks, `ON CONFLICT`, retention, advisory lock, aggregates) run against a real TimescaleDB container (Testcontainers), not H2 or mocks. |
| Raw retention | 90 days. Timescale retention policy drops old chunks. No export. |
| Aggregates | One daily job at 00:30 UTC. Rebuilds D-1 and D-2. |
| Device data | `device_type`, `os_type`, `browser`, parsed from the user agent at redirect. |
| Dropped fields | `link_id`, `country_code`, `referrer_host`. |
| Analytics access | Admin only, via `ANALYTICS_ADMIN_*`. Separate from the generator's `BASIC_AUTH_*`. Dashboard at `/analytics`. |

## Risks

- In-memory queue loses events on crash. Accepted for this phase.
- A dropped `link_created` event leaves the link without an `analytics_links` row, so the dashboard omits its clicks. Revisit with a transactional outbox if link rows must be complete.
- Dashboard data is one day old. Late events after D-2 appear only in raw rows.
- Raw heatmap reads must stay range-capped to protect the analytics DB.

## Definition of done

- Create, redirect, and not-found events reach the analytics DB without slowing the request path.
- Every number on the dashboard matches the analytics API, and the API matches raw rows.
- Analytics is admin-only and admin sees all links. Unknown short codes return 404. Generator credentials never read analytics.
- All nine plans are checked off, and the derive job is safe to rerun.
