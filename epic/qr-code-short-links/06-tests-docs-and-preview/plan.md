# Plan 06: Tests, Docs, and Preview

Status: Preview synced; smoke and manual pass pending | Depends on: 03, 04, 05 | Blocks: none

## Goal

Close the epic with checks that match the project's gates, and keep the offline
preview in sync with the React UI.

## Checks

- `cd frontend && npm run build` (the only frontend check; there is no lint or
  test script, so QR logic checks are manual or added as a script in this phase
  only if the team agrees).
- Backend is unchanged, so `./gradlew check` is run only to confirm nothing moved.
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

- [x] Run `npm run build` and record the bundle size change. Passes. JS 237.36 kB
  (gzip 75.01), CSS 28.37 kB (gzip 6.61). Size grew from the side-by-side
  QR layout CSS and the fade-in.
- [ ] Run the smoke test against the local API. Not run: no API on :8080.
- [ ] Complete the manual pass and record results in this file. Not run: no
  Docker stack. Preview QR tab checked in a headless browser instead (generate,
  canvas draws, presets, contrast alert, history row, no console errors).
- [x] Sync `docs/preview/index.html` and its inline styles. Inline CSS is now the
  full `styles.css`. QR form, design panel, history thumbs, and EN/ID copy added.
  QR renders with the same `qr-code-styling` CDN build the preview already loads.
- [x] Check `apple/` preview page. No QR content and its own standalone styles, so
  it is unaffected.
- [x] Update roadmap.md phase checkboxes and milestone checkboxes.

## Done when

Build passes, the preview matches the app, and roadmap.md reflects what was
verified. Smoke test and the Docker manual pass remain open.
