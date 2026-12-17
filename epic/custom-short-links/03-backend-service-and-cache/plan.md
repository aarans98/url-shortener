# Plan 03: Backend Service, Collisions, Idempotency, and Cache

Status: Not started | Depends on: 01, 02 | Blocks: 04, 06

## Goal

Wire the new options through the service so expiry and custom codes work for
create, replay, redirect, and cache.

## Service flow

- Extend `UrlService.generate` with options: url, principal, idempotency key,
  custom code, expires at. Keep old overloads for existing callers and tests.
- Compute `expiresAt`: custom value if set, else `createdAt + URL_TTL_DAYS`.
- If custom code is set: try one insert with that code; on collision return
  `409` custom-code taken, do not retry, and skip the code generator.
- If no custom code, keep the retry loop for generated codes.
- Keep the response as the same short URL string.

## Idempotency

- Include normalized URL, resolved `expiresAt`, and custom code in the request
  hash.
- Same key with different options returns the existing `409` conflict.
- Same key with same options returns the same short URL.
- Cleanup and retention logic stays unchanged.

## Cache

- On create and resolve, cache with the real remaining TTL
  (`expiresAt - now`), not the configured default.
- Update `UrlController` to pass parsed options from the validated request.

## Steps

- [x] Update `UrlService` and its overloads.
- [x] Update `UrlController.generate` and request hashing.
- [x] Update cache TTL calculation.
- [x] Add tests for custom code success/collision, custom expiry, both fields,
  default flow, idempotent replay, and idempotency conflict.
- [x] Verify redirect works for a 64-char code and a hyphen/underscore code, and
  an expired custom link returns 404.
- [x] Run `mvn -B test -Dtest='UrlServiceTest,UrlControllerTest,ApiIntegrationTest'`.

## Done when

Create, replay, redirect, and cache respect the new options, and default
requests behave exactly like before.
