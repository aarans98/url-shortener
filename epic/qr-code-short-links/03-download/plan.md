# Plan 03: Download

Status: Code done; manual check pending | Depends on: 02 | Blocks: 06

## Goal

Let users save the QR code as a file they can print or place in a design tool.

## Formats

- PNG at 1024 px square. Good default for slides and print proofs at normal size.
- SVG for print and scaling. Vector, so no quality loss.
- Both buttons sit below the QR preview and use the same label style as copy.

## Rules

- Save dialog: use `window.showSaveFilePicker` where available (Chromium), so the
  user picks the folder and the file name. The suggested name is
  `qr-<shortCode>.png` or `qr-<shortCode>.svg`.
- Fallback where the picker is missing (Firefox, Safari): plain download with the
  suggested name, using a Blob and an object URL, revoked after the click.
- User cancel in the dialog is not an error. Show nothing.
- PNG export uses the same design as the preview, including any logo from phase 05.
- Export is client-side. Nothing is uploaded.
- If canvas export fails (for example on an older browser), show a message
  under the buttons and keep SVG available.

## Accessibility

- Buttons have text labels, not icon-only labels.
- Focus stays on the button after download. No focus jump.
- Download buttons are disabled while a re-render is in progress.

## Steps

- [x] Add PNG export helper that renders the current design at 1024 px (`saveQrFile` in `frontend/src/qr.ts`).
- [x] Add SVG export helper that serializes the current design (same helper, `getRawData("svg")`).
- [x] Add download buttons and filename logic in the result card (`QrPreview.tsx`).
- [x] Add EN/ID labels and error copy in `frontend/src/i18n.ts`.
- [ ] Test the downloaded PNG and SVG open correctly and scan to the short URL.
- [x] Run `cd frontend && npm run build`.
- [x] Mirror the buttons in `docs/preview/index.html` (AGENTS.md sync rule).

Deviation: buttons use `aria-disabled` instead of `disabled` while busy, so the
clicked button keeps focus during the save.

## Done when

Both formats download with the correct filename, scan to the short URL, and the
PNG matches the on-screen design.
