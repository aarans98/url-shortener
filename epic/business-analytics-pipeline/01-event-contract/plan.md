# Plan 01: Event Contract

Status: Not started | Depends on: — | Blocks: 03, 04, 05

## Goal

Define the event types and JSON shape once, so the producer, worker, and DB agree.

## Location

- Module `backend/shared-events`, with its own `build.gradle`.
- The API (plan 03) and the worker (plan 05) both depend on it.
- It has no Spring, Kafka, or DB dependencies. It holds only the model and validator.

## Contract

- Event types: `link_created`, `link_redirected`, `link_not_found`.
- Common fields: `schema_version` (1), `event_id` (UUIDv7), `event_type`,
  `occurred_at` (UTC, server time), `short_code`.
- `link_created` adds `owner` and `destination_host`. No device or visitor fields.
- `link_redirected` adds `status_code` (302), `destination_host`, `device_type`,
  `os_type`, `browser`, and `visitor_hash`.
- `link_not_found` adds `status_code` (404) only.
- `device_type`: `desktop`, `mobile`, `tablet`, `unknown`.
- `os_type`: `windows`, `macos`, `linux`, `android`, `ios`, `other`, `unknown`.

## Rules

- Never store the raw IP, raw user agent, or query string.
- `destination_host` is the host only. No path, no query.
- `visitor_hash` is an HMAC with a secret key. The salt rotates daily.
  The secret comes from the environment, never from code.
- `event_id` is created once, at redirect. Retries reuse it.
- Payload stays under 1 KB.

## Steps

- [ ] Add event model with the event type, device, and OS enums.
- [ ] Add user agent parser that maps to `device_type`, `os_type`, `browser`.
  Unknown values fall back to `unknown` or `other`.
- [ ] Add host extractor and `visitor_hash` helper.
- [ ] Add schema validator for the worker. Reject unknown `schema_version`
  and missing required fields.
- [ ] Unit test: each event type serializes to the documented JSON.
- [ ] Unit test: payload is under 1 KB and has no IP, user agent, or query fields.

## Open choice

- `link_not_found` carries no destination or device fields. Confirm before plan 05 starts.

## Tests

Every rule and contract line above has a test.

- Round-trip: each sample payload in the RFC parses and serializes back unchanged.
- Negative: unknown `schema_version`, missing required field, IP/user agent/query field, payload over 1 KB.
- User agent table: sample agents map to the expected `device_type`, `os_type`, `browser`, and unknown input falls back.
- `visitor_hash`: same input and salt gives the same hash. A new daily salt gives a different hash.

## Done when

The sample payloads in the RFC round-trip through the model and validator unchanged.
Invalid payloads fail with a clear reason. Every test above passes.
