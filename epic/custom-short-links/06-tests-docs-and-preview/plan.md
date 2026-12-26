# Plan 06: Tests, Docs, Preview, and Final Checks

Status: Not started
Depends on: 01–05
Blocks: none

## Goal

Close the epic with real coverage, matching docs, a synced offline preview,
and a smoke test that exercises both new fields.

## Tests

- [ ] Add validator tests for expiry bounds and custom code rules.
- [ ] Add service tests for custom code, collision, expiry, cache TTL, and
  idempotency hash.
- [ ] Add controller/integration tests for 400, 409, and 200 paths with both
  fields.
- [ ] Add a PostgreSQL/Testcontainers check for the widened column and check
  constraint.
- [ ] Confirm metrics route tags still normalize custom codes to `/:id`.
- [ ] Run `cd backend && ./gradlew check` and fix coverage gaps.

## Smoke test and docs

- [ ] Extend `scripts/smoke-test.sh` with one generated link, one custom code
  link, one custom expiry link, and invalid input cases.
- [ ] Use a unique custom code per run so reruns do not collide.
- [ ] Update `docs/api.md`, `docs/openapi.yml`, `README.md`, and
  `docs/operations.md` where request fields or examples changed.
- [ ] Update `docs/postman/` examples.
- [ ] Add `expires_at` and `custom_code` notes to `AGENTS.md` if they become
  contract rules future agents must keep.
- [ ] Sync `docs/preview/index.html` with the new form controls, messages,
  language menu, and styles.
- [ ] Run `cd frontend && npm run build`.
- [ ] Run `docker compose config >/dev/null`.
- [ ] Run the stack and `bash scripts/smoke-test.sh http://localhost:8080`.
- [ ] Check custom code redirect at `/:id` and expired custom link at 404.

## Done when

All commands pass, docs match the shipped behavior, and the preview has the same
controls and language menu as the app.
