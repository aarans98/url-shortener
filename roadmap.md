# Roadmap: Custom Expiry and Custom Short Codes

This roadmap tracks one epic: letting users pick when a link expires and choose
their own short code. The default flow stays the same, so old clients keep
working.

## Goals

- `POST /v1/generate` accepts an optional custom expiry time (epoch seconds).
- Expiry max is 30 days from creation. Past or missing expiry falls back or fails
  with a clear error.
- `POST /v1/generate` accepts an optional custom short code, max 64 characters.
- Custom codes are validated, reserved paths are blocked, and collisions return
  a clear conflict error.
- The UI makes both options easy to use and explains every validation failure.
- The language dropdown gets a proper, accessible redesign.
- Docs, `docs/preview/index.html`, smoke tests, and coverage stay in sync.

## Epic folder

All plans live in [`epic/custom-short-links/`](epic/custom-short-links/). Every
plan stays under 50 lines and has its own checkboxes.

| # | Plan | Covers | Depends on | Status |
| --- | --- | --- | --- | --- |
| 01 | [API contract](epic/custom-short-links/01-api-contract/plan.md) | Request/response fields, error codes, docs contract | — | Done |
| 02 | [Backend validation and schema](epic/custom-short-links/02-backend-validation-and-schema/plan.md) | Migration, validators, error codes, reserved codes | 01 | Not started |
| 03 | [Backend service and cache](epic/custom-short-links/03-backend-service-and-cache/plan.md) | Custom expiry/code wiring, collisions, idempotency, cache TTL | 01, 02 | Not started |
| 04 | [Frontend form UX](epic/custom-short-links/04-frontend-form-ux/plan.md) | Custom code + expiry controls, inline validation, i18n | 01 | Not started |
| 05 | [Frontend language selector](epic/custom-short-links/05-frontend-language-selector/plan.md) | Polished accessible language dropdown | — | Not started |
| 06 | [Tests, docs, and preview](epic/custom-short-links/06-tests-docs-and-preview/plan.md) | Coverage, smoke tests, API docs, preview sync | 01–05 | Not started |

## Tracking board

- [x] Milestone 1 — Contract agreed (plan 01 done).
- [ ] Milestone 2 — Backend accepts and validates both fields (plans 02 + 03).
- [ ] Milestone 3 — UI supports both fields with clear errors (plans 04 + 05).
- [ ] Milestone 4 — Tests, docs, preview, and smoke test pass (plan 06).
- [ ] Backend `mvn -B verify` passes the 95% coverage gate.
- [ ] Frontend `npm run build` passes.
- [ ] `bash scripts/smoke-test.sh` passes against the running API.
- [ ] `docs/preview/index.html` matches the React UI changes.

## Key decisions

| Topic | Decision |
| --- | --- |
| Expiry field | `expires_at`, optional integer Unix epoch in seconds. |
| Expiry rules | Must be in the future and at most 30 days from now. Omitted means `URL_TTL_DAYS` (30 by default). |
| Custom code field | `custom_code`, optional string. Max 64 chars. |
| Custom code rules | 4–64 chars, starts with a letter or digit, then letters, digits, `-`, or `_`. Reserved names are rejected case-insensitively: `health`, `metrics`, `v1`, `api`, `assets`, `favicon.ico`, `robots.txt`. |
| Collisions | Generated codes still retry. A taken custom code returns `409` with entity `short_code`. |
| Response shape | Unchanged: `{success:true,data:{short_url}}`. |
| Language selector | Custom accessible dropdown that keeps keyboard and click-outside behavior. |

## Risks

- Migration must widen `short_code` without breaking the existing 4–6 char codes.
- Custom code validation must match between API, DB check, redirects, and metrics
  route normalization.
- Idempotency hashing must include both new options or a key could replay the
  wrong link. This is covered in plan 03.

## Definition of done

- A user can create a link with default settings, a custom expiry, a custom
  code, or both.
- Bad input shows a field-level message and never creates a broken link.
- Old requests without the new fields behave exactly as before.
- All six plans are checked off and every command in plan 06 passes.
