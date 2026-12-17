# Plan 02: Backend Schema and Input Validation

Status: In progress (validation/schema done; service wiring in plan 03) | Depends on: 01 | Blocks: 03, 06

## Goal

Make the database and backend accept custom codes up to 64 chars and validate
the new request fields before any write happens.

## Schema

- Add Flyway `V4__custom_short_codes.sql`.
- Drop the old 4–6 char check and `VARCHAR(6)` width.
- Change `short_code` to `VARCHAR(64)`.
- Add a check for 4–64 chars: starts alphanumeric, then letters, digits, `-`, `_`.
- Keep the unique index. Existing rows still pass the new check.

## DTO and request validation

- Add `expiresAt` (Long) and `customCode` (String) to `GenerateUrlRequest`.
- Validate `expires_at` with the injected clock: reject non-integers, past or
  now, and values later than `createdAt + 30 days`.
- Validate `custom_code` after trim: 4–64 chars, allowed pattern, and not a
  reserved path (`health`, `metrics`, `v1`, case-insensitive).
- Add error factories in `ErrorUtils` using the causes from plan 01.
- Add `CustomCodeValidator` or extend `ShortCodeValidator` so API, redirect, and
  metrics rules cannot drift.

## Steps

- [x] Write and test migration `V4__custom_short_codes.sql`.
- [x] Update `GenerateUrlRequest` and `GenerateUrlRequestValidator`.
- [x] Update `ShortCodeValidator.isValid` for custom codes on redirect and route
  normalization. Keep generated codes at the configured 4–6 char length.
- [x] Add `ErrorUtils` methods for expiry and custom code failures.
- [x] Add unit tests for 4/64 chars, bad chars, reserved names, past expiry, exact
  30-day expiry, over 30 days, and non-numeric expiry.
- [x] Run `mvn -B test -Dtest='GenerateUrlRequestValidatorTest,ShortCodeValidatorTest'`.

## Done when

Invalid input fails with the documented error and valid input reaches the
service unchanged. The migration runs on PostgreSQL and H2 test setups.
