# Plan 09: Observability, Tests, and Docs

Status: In progress | Depends on: 03, 05, 06, 07, 08 | Blocks: —

## Goal

Make the pipeline observable, tested end to end, and documented. Keep the docs in sync
with the code and the dashboard.

## Metrics

Emit only through `InstrumentationService`. No `short_code` label. Names as in RFC-0002 §10:

- Counters: `analytics_events_offered_total`, `analytics_events_dropped_total{reason}`,
  `analytics_publish_errors_total{error_class}`, `analytics_worker_inserted_total`,
  `analytics_worker_conflicts_total`, `analytics_dlq_total{reason}`,
  `analytics_derive_failures_total`.
- Gauges: `analytics_queue_depth`, `analytics_derive_last_success_timestamp`.
- Histogram: `analytics_publish_seconds`.

## Grafana panels

- Redirect p99, queue depth, drops per second.
- Worker insert rate, conflicts, DLQ by reason.
- Derive freshness and failures.
- Raw hypertable chunk count and disk use. Retention job status.

Alerts: retention job failed or chunk count above retention plus 2 days. Derive last success older than 26 hours. DLQ rate above zero.

## Tests

- Unit tests from plans 01, 03, 05, 06, 07, 08 stay green.
- Integration test: create a link, redirect it, run the worker, run the derive job,
  call the API. Assert the counts match.
- Replay test: rerun the derive job for one date. Output is identical.
- Load check: redirect p99 with analytics on versus off.
- Coverage gate: backend coverage meets the project threshold.
- Plans 01–08: every test list in those plans runs and passes in CI.

## Docs

- Update `docs/api.md` and `docs/openapi.yml` with the four analytics endpoints.
- Add a pipeline runbook section to `docs/operations.md`: start order, DLQ replay, derive rerun.
- Add every `ANALYTICS_*` variable to `.env.example`, without secrets.
- Sync `docs/preview/sample-dashboard-mockup/` with the final dashboard from plan 08.
- Change RFC-0002 status from Proposed to Implemented once all milestones pass.

## Steps

- [x] Wire all metrics listed above through `InstrumentationService`.
- [x] Add Grafana dashboard JSON with the panels listed above.
- [x] Add alert rules for the conditions above. Four rules in `monitoring/prometheus/rules/analytics-alerts.yml`, loaded by Prometheus. `promtool check rules` passes.
- [x] Write the integration test and the replay test.
- [ ] Run the load check and record the numbers in the PR description.
- [x] Update API docs, OpenAPI, operations runbook, and `.env.example`.
- [x] Update the preview page to match the built dashboard.

## Done when

Every metric in the list is visible in Grafana. The integration and replay tests pass.
Docs match the code. The roadmap tracking board is fully checked.
Every test in plans 01–08 passes.
