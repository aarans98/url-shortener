# Plan 05: Design Options

Status: Code done, scan test pending | Depends on: 02 | Blocks: 06

## Goal

Let users style the QR code so it looks good on a poster, flyer, or product
page, without making it hard to scan.

## Controls

- Foreground color and background color, with hex input and color picker.
- Dot style: square, rounded, dots, classy.
- Corner square and corner dot style.
- Optional two-color gradient (linear, top to bottom or left to right).
- Custom center logo: the user uploads their own image, which sits in the
  center of the QR.

## Presets

Ship 4 to 6 presets with names, for example "Clean", "Sunset", "Night", "Mint",
"Bold". Each preset is a full design object, so applying one replaces all
controls. Users can then tweak it.

## Scan safety

- Contrast check between foreground and background. Require at least 4.5:1 for
  body colors. Block the design and explain the problem if it fails.
- Logo requires error correction H. Logo covers at most 20% of the QR width.
- Test every preset with a phone camera and one other scanner app before release.
- Show a live preview. Reset-to-default button always present.

## Rules

- Design changes re-render the preview only after a short pause, not on every
  color drag event.
- Uploaded logo is read locally as a data URL. It is not sent to the API.
  Reject files over 1 MB and non-image types.
- Design settings are plain JSON. The same object is saved in history (phase 04).

## Steps

- [x] Define the design settings type and default design.
- [x] Add controls panel with labels for all options in `frontend/src/`.
- [x] Add presets and reset.
- [x] Add contrast check and logo rules with clear messages under each control.
- [x] Add logo upload with size and type checks and a remove button.
- [x] Add EN/ID copy in `frontend/src/i18n.ts`.
- [ ] Scan-test each preset on a phone and record results here.
- [x] Run `cd frontend && npm run build`.

## Done when

Users can pick a preset or build a custom style, see it live, and download it.
Every preset scans on a phone, and low-contrast choices are blocked with a clear
explanation.
