# Plan 04: Frontend Form UX for Custom Expiry and Code

Status: In progress (code done; manual browser and a11y check pending) | Depends on: 01 | Blocks: 06

## Goal

Let users set an optional custom code and expiry without making the simple
shorten flow harder. Every failed check says what is wrong and where.

## Form design

- Keep the main URL field and Shorten button first.
- Add an optional "Custom code" field with the short domain as a prefix. Show a
  char count (max 64), allowed characters, and helper text.
- Add an optional expiry control:
  - default "30 days" stays selected;
  - presets for 1 day, 7 days, 30 days;
  - "Custom date and time" opens a `datetime-local` input.
- Set `min` to now and `max` to now + 30 days on the date input.
- Show a short summary like "Expires on 20 Dec 2026, 14:30".
- Convert the chosen date to Unix epoch seconds for `expires_at`.
- Send `custom_code` only when filled and `expires_at` only when custom.

## Validation and errors

- Validate on blur and submit for URL, custom code, and expiry.
- Block submit for short/long/bad-char/reserved codes and past or over-30-day
  expiry. Show each message under its field, not only in the top alert.
- Set `aria-invalid` and `aria-describedby` and focus the first invalid field.
- Map API `entity` (`url`, `short_code`, `expires_at`) back to its field.
- Keep the 401 credentials message and unreachable API message.
- Show real expiry on the result card and recent links. Old recent items without
  a stored expiry fall back to the configured TTL.

## Steps

- [x] Update `frontend/src/api.ts` request body and `ShortLink` expiry field.
- [x] Update `frontend/src/App.tsx` state, validation, and result display.
- [x] Add EN/ID copy in `frontend/src/i18n.ts` for labels, helpers, and errors.
- [x] Add light/dark styles in `frontend/src/styles.css`.
- [ ] Check tab order, labels, announcements, and mobile layout.
- [x] Run `cd frontend && npm run build`.

## Done when

Default, custom-code, custom-expiry, and combined links all work, and every
invalid case explains itself beside the field.
