# Frontend AGENTS

## Structure
- Small flat SPA (no router/state library/subfolders): `src/main.tsx` mounts `App` and imports global `styles.css`; `src/App.tsx` holds all UI/state/handlers; `src/api.ts` owns network calls; `src/types.ts` shared types; `src/icons.tsx` inline SVG components; `src/i18n.ts` holds the English/Indonesian copy dictionary and language detection; `src/vite-env.d.ts` types `VITE_*` env vars.
- Canonical verification is `npm run build` (`tsc && vite build`); `tsconfig` is strict with `noUnusedLocals`/`noUnusedParameters` (unused code fails build). No lint/format/test script.

## App patterns (`src/App.tsx`)
- Plain React hooks only. Module-level pure helpers handle input normalization, expiry formatting, and guarded `sessionStorage`/`localStorage` access (`snip.auth.*`, `snip.recent.v1`, `snip.theme`, `snip.lang`, max 6 recent links, deduped by `shortUrl`).
- Theme/language preferences are `localStorage`-backed; theme defaults to `prefers-color-scheme` and language to `navigator.language`. All user-facing copy (including aria labels and errors) goes through `messages[language]`; never hardcode strings in `App.tsx`. The `<html lang>`, `document.title`, and meta description are updated in an effect.
- Health polling: call `fetchHealth()` on mount then every 15s with cleanup/active-flag guard; states map to `checking|online|degraded|offline` UI.
- Preserve existing a11y patterns when editing (`role="status"/"alert"`, `aria-live`, `aria-invalid`, `aria-describedby`, `aria-pressed`, labeled icon buttons).

## API/auth/error conventions (`src/api.ts`)
- `apiBaseUrl()` uses `VITE_API_BASE_URL` (default `http://localhost:8080`), trailing slashes stripped; browser calls the API directly (nginx does not proxy).
- `generateShortUrl()` POSTs `/v1/generate` with JSON body and manually built Basic auth header (`TextEncoder` + `btoa`, UTF-8 safe). On non-2xx it parses backend envelope `{success:false,errors:[...]}` into `ApiError` (message = first `cause`); unexpected success shape throws `ApiError(500)`.
- `fetchHealth()` GETs `/health` with a short timeout and returns `null` on any failure/unexpected body (do not make it throw; `App.tsx` depends on null). UI maps 401 to opening the credentials panel.
- Auth/TTL defaults come from `VITE_DEFAULT_AUTH_USERNAME`/`VITE_DEFAULT_AUTH_PASSWORD`/`VITE_URL_TTL_DAYS` (demo convenience; credentials are client-side).

## Styling / assets
- Single global stylesheet `src/styles.css` using `:root`/`:root[data-theme="dark"]` CSS custom properties with a `:root[data-theme="light"]` palette override; role-named classes/state modifiers; responsive at `max-width: 640px` and respects `prefers-reduced-motion`. Reuse existing vars/classes rather than adding new styling systems. The inline bootstrap script in `index.html` sets `data-theme`/`lang` before paint to avoid a flash.
- `docs/preview/index.html` mirrors the top of `src/styles.css` verbatim (keep them in sync) and re-implements the theme/language controls for the offline demo; its preview-only CSS lives below the "Static preview additions" marker.
- No webfont is loaded despite the "Inter" stack; icons are local SVG components, not an icon package.

## Build/runtime gotchas
- `VITE_*` values are compile-time (see `vite-env.d.ts`); runtime env changes require rebuilding the image/bundle.
- `vite.config.ts` binds dev/preview to `0.0.0.0:3000`. `Dockerfile` is a two-stage Node build -> `nginx:1.27-alpine` serving `dist/`; `nginx.conf` provides SPA fallback (`try_files ... /index.html`), `/health` 200, and static-asset caching headers. Extend the asset cache regex if adding non-covered asset types.
- `npm run dev` / StrictMode double-invokes effects in dev; keep effect cleanup/idempotence intact.
