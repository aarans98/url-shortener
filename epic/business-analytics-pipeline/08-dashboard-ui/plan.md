# Plan 08: Dashboard UI

Status: In progress (browser check pending) | Depends on: 07 | Blocks: 09

## Goal

Build the analytics dashboard in the existing frontend, with the layout and style of
[the sample dashboard](../../../docs/preview/sample-dashboard-mockup/index.html).
Use the mockup as a visual reference. Do not ship its HTML, Tailwind CDN, or mock data.

## Location

- Lives in `frontend/` (React 18 + Vite, package `url-shortener-ui`), not in `backend/`.
- Separate from the backend modules. It calls the analytics API from plan 07 over HTTP.
- Add the page under `frontend/src/` next to the existing panels (for example `AnalyticsPage.tsx`).

## Layout

- Sidebar: Analytics nav item active. Scope card shows "All links (Admin)".
- Route: `/analytics`, admin only. No view toggle on the shortener page. Admin login is separate from the generator's Basic auth.
- Header: title, one-line subtitle, Reset, and Export CSV.
- Filter bar: date presets 7d, 30d, 90d (UTC). Link multi-select with search.
  Device, OS, browser, and event type selects.
- KPI row: clicks, unique visitors, links created, active links, not-found hits.
- Trend: clicks and uniques per day, links created as an overlay.
- Top links table: code, clicks, uniques, last clicked.
- Breakdowns: device type, OS, browser.
- Heatmap: hour by weekday. Range capped at 30 days.
- Footer: data completeness (dropped as a share of offered) and last derive date.

## Steps

- [x] Add the analytics page and route in the existing frontend.
- [x] Add API client for the four endpoints from plan 07.
- [x] Add filter state. Every panel reads the same filter state.
- [x] Add KPI, trend, table, breakdown, and heatmap components.
- [x] Add loading, empty, and error states for each panel.
- [x] Add Export CSV for the current table view.
- [x] Reuse the mockup's colors: orange brand, neutral grays, same card and border style. Visual check pending.
- [x] Label bot-prone counts as "raw hits" in the subtitle or tooltip.
- [x] Test: each filter change refetches and updates every panel.
- [x] Test: heatmap rejects ranges over 30 days in the UI before calling the API.
- [ ] Browser check at 1280px and 390px with Playwright. Open: trend axis labels small and "Last clicked" column needs horizontal scroll at 390px.

## Tests

- Filters: each filter change refetches and updates every panel (spy on API calls).
- Heatmap: a range over 30 days is blocked in the UI before any API call.
- States: loading, empty, and error states render for each panel.
- Export CSV: the file rows match the table rows on screen.

## Done when

Numbers on screen match the API for the same filters. The layout matches the mockup
on desktop and on mobile widths. Every panel has loading, empty, and error states.
Every test above passes.
