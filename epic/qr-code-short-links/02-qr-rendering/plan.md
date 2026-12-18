# Plan 02: QR Rendering

Status: Code done; scan check pending | Depends on: 01 | Blocks: 03, 04, 05

## Goal

Show a QR code for each short link created on the QR tab. The QR encodes the
exact `shortUrl` the API returned, so it always matches the redirect target.

## Library choice

- Render in the browser. The API already returns the short URL, so no backend
  change is needed.
- Candidate: `qr-code-styling` (MIT). It supports dot and corner styles,
  gradients, and an image in the center, which phase 05 needs. Check its
  maintenance status and gzipped size before adding it.
- Fallback if the bundle is too large: `qrcode` for plain SVG, with design
  options limited to color.
- Record the choice and size in this plan before merging.

## Rendering rules

- Encode the full `shortUrl` string. Do not encode the long URL.
- Default error correction level: M. Raise to H when a logo is added (phase 05).
- Default output: SVG preview in the result card, sized for mobile widths.
- Quiet zone of at least 4 modules on every side.
- Re-render only when the short URL or design changes, not on every keystroke.
- Render failures show a message under the QR panel and keep the short link
  visible so the user can still copy it.

## Result card

- Show the short link, copy button, and expiry in the same place as the URL tab.
- Show the QR preview beside the link on wide screens and below it on mobile.
- Add `aria-label` to the QR image with the short link text. Decorative
  duplicates are `aria-hidden`.

## Steps

- [x] Confirm library license, maintenance, and gzipped size; note result here.
      Result: `qr-code-styling` 1.9.2, MIT, last published 2025-04-11. Browser
      bundle 48 kB raw, about 14 kB gzipped.
- [x] Add dependency in `frontend/package.json` and lockfile with `npm install`
      (pinned to `1.9.2`).
- [x] Create a QR rendering helper in `frontend/src/qr.ts` (`createQrCode`) and
      a `QrPreview` component that draws it into the result card.
- [x] Wire the QR tab result to the helper after a successful generate call.
- [x] Add reduced-motion safe styles for the QR reveal (`qr-in`, covered by the
      global reduced-motion block).
- [ ] Verify the rendered code decodes to the `shortUrl` with a scanner app.
- [x] Run `cd frontend && npm run build`.

## Done when

A successful QR-tab generate shows a QR code that scans to the exact short URL,
and failure states keep the short link usable.
