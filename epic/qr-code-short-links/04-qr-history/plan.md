# Plan 04: QR History

Status: Not started | Depends on: 02 | Blocks: 06

## Goal

Keep past QR codes so users can open one again, download it, or copy its link
without generating a new short URL.

## Storage

- Store entries in `localStorage` under a new key, separate from the recent
  links key. Do not change the recent links format.
- Each entry holds: `shortUrl`, `shortCode`, `actualUrl`, `createdAt`,
  `expiresAt`, and the design settings from phase 05.
- Do not store the rendered image. Re-render from the stored settings to keep
  storage small.
- Cap at 20 entries. Newest first. Oldest entries drop when the cap is exceeded.
- Reads validate each item and skip bad ones, the same way `loadRecent` does.
  A corrupt item must not break the whole list.

## Behavior

- A "Past QR codes" list sits below the QR result card on the QR tab.
- Selecting an item re-renders it in the result card with its saved design.
- Copy and download work from history entries.
- Expired entries show an "Expired" label. The QR still renders because it
  encodes the link, but the label tells the user the redirect will fail.
- "Clear history" asks for confirmation before deleting.
- If `localStorage` is full or blocked, the list still works for the session
  and a short notice explains that history will not persist.

## Steps

- [ ] Add history storage key, types, and validated loader in `frontend/src/`.
- [ ] Save an entry after each successful QR generate call.
- [ ] Add the history list UI with select, copy, download, and clear actions.
- [ ] Add expired state and EN/ID copy in `frontend/src/i18n.ts`.
- [ ] Test: reload keeps entries, cap works at 20, corrupt item is skipped.
- [ ] Run `cd frontend && npm run build`.

## Done when

Past QR codes survive a reload, reopen with their original design, and show
expired state when the link has passed its expiry.
