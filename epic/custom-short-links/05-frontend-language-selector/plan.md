# Plan 05: Polish the Language Selector

Status: In progress (code done; mouse, keyboard, and narrow-screen check pending)
Depends on: none
Blocks: 06

## Goal

Replace the plain native language dropdown with a small, polished menu that
matches the theme toggle and still works for keyboard and screen-reader users.

## Behavior

- Trigger button shows the globe icon, current language, and chevron.
- Menu lists "English" and "Bahasa Indonesia" with a check on the active one.
- Clicking outside or pressing Escape closes the menu.
- Enter or Space opens it. Arrow keys move through options.
- Selecting an option updates the language, saves it to local storage, and
  closes the menu.
- Keep the label "Language" for screen readers, with `aria-haspopup="listbox"`
  and `aria-expanded`.
- Keep the current topbar height and spacing on desktop and mobile.
- Use the existing CSS variables for light and dark themes.

## Steps

- [x] Add a small `LanguageMenu` component or local block in
  `frontend/src/App.tsx`.
- [x] Add menu styles in `frontend/src/styles.css`, including focus rings and
  open state.
- [x] Add any needed aria copy in `frontend/src/i18n.ts`. None needed; the
  existing `controls.language` label is reused.
- [x] Remove the old `<select>` styling. The chevron stays, used by the menu trigger.
- [ ] Test mouse, keyboard, and narrow-screen layout.
- [x] Run `cd frontend && npm run build`.

## Done when

The language selector looks intentional, matches the rest of the topbar, and
can be used without a mouse.
