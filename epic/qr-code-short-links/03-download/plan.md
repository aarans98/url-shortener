# Plan 03: Download

Status: Not started | Depends on: 02 | Blocks: 06

## Goal

Let users save the QR code as a file they can print or place in a design tool.

## Formats

- PNG at 1024 px square. Good default for slides and print proofs at normal size.
- SVG for print and scaling. Vector, so no quality loss.
- Both buttons sit below the QR preview and use the same label style as copy.

## Rules

- Filename: `qr-<shortCode>.png` or `qr-<shortCode>.svg`. The short code is
  already validated, so it is safe in a filename.
- PNG export uses the same design as the preview, including any logo from phase 05.
- Use a Blob and an object URL. Revoke the object URL after the click.
- Export is client-side. Nothing is uploaded.
- If canvas export fails (for example on an older browser), show a message
  under the buttons and keep SVG available.

## Accessibility

- Buttons have text labels, not icon-only labels.
- Focus stays on the button after download. No focus jump.
- Download buttons are disabled while a re-render is in progress.

## Steps

- [ ] Add PNG export helper that renders the current design at 1024 px.
- [ ] Add SVG export helper that serializes the current design.
- [ ] Add download buttons and filename logic in the result card.
- [ ] Add EN/ID labels and error copy in `frontend/src/i18n.ts`.
- [ ] Test the downloaded PNG and SVG open correctly and scan to the short URL.
- [ ] Run `cd frontend && npm run build`.

## Done when

Both formats download with the correct filename, scan to the short URL, and the
PNG matches the on-screen design.
