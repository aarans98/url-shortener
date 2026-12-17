# Plan 01: API Contract for Custom Expiry and Short Codes

Status: Done | Depends on: none | Blocks: 02, 03, 04

## Goal

Lock the request and error contract before code changes. Keep the response
envelope unchanged so old clients keep working.

## Field rules

- `url` stays required.
- `custom_code` is optional. Allowed: 4–64 chars, starts with a letter or digit,
  then letters, digits, `-`, or `_`. Reserved names are rejected.
- `expires_at` is optional. Unix epoch seconds as an integer. Must be in the
  future and at most 30 days from now.
- Omitted `expires_at` uses `URL_TTL_DAYS` (30 by default).
- Omitted `custom_code` generates a code like today.

## Example request

```json
{"url":"https://example.com/a/very/long/path","custom_code":"launch-2027","expires_at":1798761600}
```

## Errors to document

| Status | Code | Entity | Cause |
| --- | ---: | --- | --- |
| 400 | `900400` | `url` | `Invalid url format` (existing) |
| 400 | `901400` | `url` | `Missing mandatory field` (existing) |
| 400 | `900400` | `expires_at` | `Expiry time must be in the future` |
| 400 | `900400` | `expires_at` | `Expiry time cannot exceed 30 days` |
| 400 | `900400` | `expires_at` | `Invalid expiry time` |
| 400 | `900400` | `short_code` | `Invalid custom short code` |
| 409 | `900409` | `short_code` | `Custom short code already in use` |

## Steps

- [x] Add both fields and rules to `docs/api.md` and `docs/openapi.yml`.
- [x] Add Postman examples for code, expiry, and both combined.
- [x] Note custom codes live on root `/:id` and list reserved names.
- [x] Confirm response stays `{success:true,data:{short_url}}` and error entity
  values are safe for metrics tags.

## Done when

The contract is reviewed, matches the rules above, and plans 02–04 can be built
without guessing names or messages.
