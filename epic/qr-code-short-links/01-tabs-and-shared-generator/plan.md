# Plan 01: Tabs and Shared Generator

Status: Code done; manual browser check pending | Depends on: none | Blocks: 02

## Goal

Add a tab switcher so users can move between the URL shortener and the QR
code view. The QR tab accepts the same input and runs the same checks as the
URL tab, so users do not learn a second flow.

## Tab design

- Two tabs: "Short link" (default) and "QR code". Both sit above the form card.
- Use `role="tablist"`, `role="tab"`, `role="tabpanel"`, `aria-selected`, and
  `aria-controls`. Only the active tab is in the tab order.
- Arrow keys move focus between tabs; Enter and Space activate them.
- Keep the active tab in `localStorage` so a reload returns to the same view.
- Tab labels and panel names are added to `frontend/src/i18n.ts` (EN/ID).

## Shared generator

- Pull the URL, custom code, and expiry fields into one component used by both
  tabs. Keep the existing `validateCustomCode` and expiry rules in one place.
- Each tab keeps its own draft. Switching tabs must not clear input or results.
- Both tabs call `generateShortUrl` from `frontend/src/api.ts`. No new API call
  is added for the QR tab.
- Errors from the API (401, 400/409 with `entity`, unreachable) appear under the
  matching field in both tabs.

## Steps

- [x] Add tab state and persistence key (`snip.tab.v1`) in `frontend/src/App.tsx`.
- [x] Extract the form, validation, and result card into `frontend/src/GeneratorPanel.tsx`, with pure helpers in `frontend/src/generator.ts`.
- [x] Render the result card per tab, unchanged in behavior.
- [x] Add a QR tab panel that shows the same form and a placeholder slot.
- [x] Add tab keyboard handling (Arrow keys, Home, End) and roving tabindex.
- [x] Add EN/ID copy in `frontend/src/i18n.ts`.
- [x] Add tab styles in `frontend/src/styles.css` for light and dark themes.
- [x] Add tab indicator slide (200 ms) and panel fade-in (220 ms), both `transform`/`opacity` only.
- [x] Sync tab bar, styles, and tab script in `docs/preview/index.html`.
- [x] Run `cd frontend && npm run build`.
- [ ] Manual browser pass: draft kept across tabs, errors match on both tabs, reduced motion, 375 px width.

## Done when

Both tabs accept the same input, return the same errors for the same mistakes,
and switching tabs keeps each draft. Keyboard-only users can reach and change
tabs.
