# Epic: QR Codes for Short Links

Goal: after a short link is generated, show a QR code for it. Users can download
the QR code, find past QR codes, and style the design for a more catchy look.

## Scope decisions

- QR codes are rendered in the browser from the short URL returned by
  `POST /v1/generate`. No backend endpoint or database change is planned.
- The QR tab uses the same validation, custom code, expiry, and error handling
  as the URL tab. Both tabs call the same generate path.
- QR history and design presets live in `localStorage`, like recent links do
  today. History is per browser and does not sync across devices.
- Every frontend change in this epic includes an animation (see AGENTS.md).
- QR styling covers colors, shapes, gradients, and a user-uploaded center logo. Every design must still scan, so contrast and error correction are checked.

## Requirement map

| # | Requirement | Phase |
|---|-------------|-------|
| 1 | Switch tabs between URL shortener and QR code | 01 |
| 2 | QR tab has the same behavior as the URL tab | 01, 02 |
| 3 | Download the QR code | 03 |
| 4 | See past generated QR codes | 04 |
| 5 | Customize the QR design | 05 |

## Phases

| Phase | Plan | Status | Depends on | Blocks |
|-------|------|--------|------------|--------|
| 01 | [Tabs and shared generator](01-tabs-and-shared-generator/plan.md) | Code done, manual check pending | none | 02 |
| 02 | [QR rendering](02-qr-rendering/plan.md) | Code done, scan check pending | 01 | 03, 04, 05 |
| 03 | [Download](03-download/plan.md) | Code done, manual check pending | 02 | 06 |
| 04 | [QR history](04-qr-history/plan.md) | Code done, manual check pending | 02 | 06 |
| 05 | [Design options](05-design-options/plan.md) | Code done, scan test pending | 02 | 06 |
| 06 | [Tests, docs, and preview](06-tests-docs-and-preview/plan.md) | Preview synced, smoke and manual pending | 03, 04, 05 | none |

## Milestones

- [ ] M1: QR tab works end to end with the default design (phases 01 and 02)
- [ ] M2: Download and history are usable (phases 03 and 04)
- [ ] M3: Design options ship with contrast checks (phase 05)
- [x] M4: Build, preview, and docs are in sync (phase 06)

## Phase progress

### 01 Tabs and shared generator

- [x] Tab switcher with URL and QR tabs
- [x] Shared generate path and form validation
- [x] Keyboard and screen reader support for tabs
- [ ] Manual browser pass (phase 01 plan)

### 02 QR rendering

- [x] Client-side QR library chosen and bundle size checked
- [x] QR generated from the returned short URL
- [x] Default design and error correction level set
- [ ] Scan check: decodes to the short URL (manual)

### 03 Download

- [x] PNG download (save dialog, fallback download)
- [x] SVG download (save dialog, fallback download)
- [x] Filename uses the short code
- [ ] Manual check: saved PNG and SVG open and scan to the short URL

### 04 QR history

- [x] Stored history with cap and migration-safe reads
- [x] Re-open a past QR without a new API call
- [x] Expiry shown on past QR entries (Expired badge when past)
- [ ] Manual check: reload keeps entries, cap works at 20, corrupt item skipped

### 05 Design options

- [x] Color, dot, corner, and gradient controls
- [x] Preset styles for catchy looks
- [x] Custom center logo upload with contrast and scan checks
- [ ] Phone scan test for each preset (manual)

### 06 Tests, docs, and preview

- [x] EN and ID copy for all new UI
- [x] `npm run build` passes
- [x] `docs/preview/index.html` synced with new styles
- [ ] Smoke and manual scan checks recorded

## Future scope

- Sync QR history through the backend so it works across devices. Needs a new
  endpoint and table.
