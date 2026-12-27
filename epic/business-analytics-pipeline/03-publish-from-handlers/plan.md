# Plan 03: Publish From Handlers

Status: Not started | Depends on: 01, 02 | Blocks: 05, 09

## Goal

Redirect and create handlers offer events to an in-memory queue and return at once.
A background producer sends events to Kafka. Analytics never blocks a request.

## Location

- Lives in the API module (`backend/`), not in the worker.
- Uses the event model from `backend/shared-events` (plan 01).

## Behavior

- Redirect offers `link_redirected` or `link_not_found` after the 302 or 404 is ready.
- Create offers `link_created` after the response is built.
- Queue is bounded. Capacity from `ANALYTICS_QUEUE_CAPACITY` (default 10000).
- Queue full: drop the newest event and count it.
- Producer retries, then drops. Count the error and move on.
- Shutdown: flush for up to 5 seconds. Count what remains as `reason="shutdown"`.
- `ANALYTICS_ENABLED=false` (default): use a no-op publisher. No Kafka calls.

## Steps

- [ ] Add bounded queue with non-blocking `offer`.
- [ ] Add producer thread that takes events and produces with key = `event_id`.
- [ ] Add publisher interface with a real and a no-op implementation.
- [ ] Wire the redirect handler to offer after the response is built.
- [ ] Wire the create handler to offer after the response is built.
- [ ] Emit counters through `InstrumentationService` only:
  `analytics_events_offered_total`, `analytics_events_dropped_total{reason}`,
  `analytics_queue_depth`, `analytics_publish_errors_total{error_class}`,
  `analytics_publish_seconds`.
- [ ] Add shutdown hook with the 5-second flush.
- [ ] Unit test: full queue drops the event and returns in under 1 ms.
- [ ] Unit test: disabled mode makes no producer calls.
- [ ] Unit test: `event_id` is unchanged across producer retries.

## Tests

- Queue full: `offer` returns rejected without blocking, and the drop counter increments.
- Disabled mode: zero producer calls.
- Retry: `event_id` is identical on every retry attempt.
- Shutdown: flush stops at 5 seconds, and leftover events count as `reason="shutdown"`.
- Handler: redirect and create responses (status, headers, body) match with analytics on and off.

## Done when

Redirect p99 is the same with `ANALYTICS_ENABLED` on and off in a short load run.
Dropped events show up in the counters, never as request errors. Every test above passes.
