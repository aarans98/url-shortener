# Plan 06: Tests, Docs, and Preview

Status: Not started | Depends on: 03, 04, 05 | Blocks: none

## Goal

Close the epic with checks that match the project's gates, and keep the offline
preview in sync with the React UI.

## Checks

- `cd frontend && npm run build` (the only frontend check; there is no lint or
  test script, so QR logic checks are manual or added as a script in this phase
  only if the team agrees).
- Backend is unchanged, so `mvn -B verify` is run only to confirm nothing moved.
- Smoke test: `bash scripts/smoke-test.sh http://localhost:8080` still passes.
- Manual pass in the local stack (`docker compose up --build`) for the QR tab:
  generate, download PNG and SVG, reload history, apply each preset, scan result.
- Keyboard-only pass for tabs, form fields, and download buttons.
- Check light and dark themes and a 375 px mobile width.

## Docs

- Update `README.md` or the frontend section if it lists features.
- `docs/api.md` only changes if a backend change happens. This epic plans none.
- Add a short QR note to `docs/operations.md` only if the team needs a support
  answer for "my QR scans to an expired link" (the QR encodes the link, so
  expiry applies).

## Preview sync

- Update `docs/preview/index.html` with the tab layout, QR panel, and the
  inline copy of `frontend/src/styles.css`. AGENTS.md requires this for any
  React UI change.
- The preview is a static demo. QR rendering there can use the same library
  build or a static SVG sample. Note the choice in this plan.
- Confirm `.github/workflows/pages.yml` still deploys the preview.

## Steps

- [ ] Run `npm run build` and record the bundle size change.
- [ ] Run the smoke test against the local API.
- [ ] Complete the manual pass and record results in this file.
- [ ] Sync `docs/preview/index.html` and its inline styles.
- [ ] Check `apple/` preview page is unaffected or update it if it shares styles.
- [ ] Update roadmap.md phase checkboxes and milestone checkboxes.

## Done when

Build and smoke test pass, the manual pass is recorded, the preview matches the
app, and roadmap.md shows all phases complete.
