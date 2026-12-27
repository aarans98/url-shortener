# Plan 07: Analytics API

Status: Not started | Depends on: 06 | Blocks: 08, 09

## Goal

Serve read-only analytics from the aggregate tables. Every endpoint uses Basic auth
and returns only the caller's links, unless the caller is an admin.

## Endpoints

| Method | Path | Source |
| --- | --- | --- |
| GET | `/v1/analytics/overview` | `daily_business_stats`, `daily_link_stats` |
| GET | `/v1/analytics/links` | `daily_link_stats` |
| GET | `/v1/analytics/breakdown` | `daily_dim_stats` |
| GET | `/v1/analytics/heatmap` | Raw `analytics_events`, range capped at 30 days |

The heatmap endpoint is an addition to RFC-0002. The RFC names the heatmap but no endpoint.

## Query rules

- `from`, `to`: `YYYY-MM-DD`, UTC, inclusive. Both required. `from` not after `to`.
  Range at most 90 days (30 for heatmap).
- `links`: `short_code` optional. `page` default 1. `size` default 20, max 100.
- `breakdown`: `dim` required, one of `device_type`, `os_type`, `browser`.

## Errors

Envelope: `{"success":false,"errors":[{"code","entity","cause"}]}`.

| Code | HTTP | Entity | Cause |
| --- | ---: | --- | --- |
| `900400` | 400 | `date_range` | Missing, bad, reversed, or over the range cap. |
| `900400` | 400 | `dim` | Missing or not allowed. |
| `900400` | 400 | `page`, `size` | Not an integer, or out of range. |
| `900401` | 401 | `auth` | Missing or wrong Basic credentials. |
| `900404` | 404 | `short_code` | Not found, or owned by another user. Same response for both. |
| `900500` | 500 | `internal` | Server error. |

`entity` stays fixed. Never echo user input.

## Steps

- [ ] Add controllers and request validators for the four endpoints.
- [ ] Add owner scope: join `analytics_links` on `short_code`, filter by caller.
- [ ] Add admin scope. Decide where the admin flag comes from (config or user table).
- [ ] Read only aggregates for overview, links, and breakdown. Never raw rows, except heatmap.
- [ ] Add pagination for links.
- [ ] Map every row to the error codes above. Test each code.
- [ ] Test: non-owner asking for another user's `short_code` gets the same 404 as a missing link.

## Tests

Integration tests with a mocked repository and cache, following
`JavaServiceIntegrationTest`. They run real HTTP routing, validation, and service wiring.

- Contract: each endpoint's response matches its shape in `openapi.yml`.
- Error codes: each row in the Errors table has one test.
- Range cap: 90 days is allowed and 91 is rejected. Heatmap: 30 is allowed and 31 is rejected.
- Auth: missing and wrong credentials return `900401`.
- Not found: a missing link and another owner's link return the same `900404` body.

Owner-scope SQL (the `analytics_links` join, owner filter, pagination over real rows)
runs against the real Postgres container from plan 04, not mocks.

## Done when

Each endpoint returns the documented shape. Every error code has a test.
A non-owner never sees another owner's numbers. Every test above passes.
