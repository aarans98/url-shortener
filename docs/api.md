# URL Shortener API Contract

Base URL for the local stack: `http://localhost:8080`.

All request and response bodies are JSON unless stated otherwise. The API is
versioned in the path (`/v1`).

## Authentication

`POST /v1/generate` requires HTTP Basic authentication:

```http
Authorization: Basic Base64(username:password)
```

Local defaults are `admin` / `admin`. They are configured with
`BASIC_AUTH_USERNAME` and `BASIC_AUTH_PASSWORD`.

The redirect endpoints are public. A browser click cannot attach an
`Authorization` header, so requiring auth on redirects would break the product.

## Response envelope

Successful generate response:

```json
{
  "success": true,
  "data": {
    "short_url": "http://localhost:8080/aB12Z9"
  }
}
```

Error response:

```json
{
  "success": false,
  "errors": [
    {
      "code": "900400",
      "entity": "url",
      "cause": "Invalid url format"
    }
  ]
}
```

The `errors` array is present so future validation can return multiple errors
without breaking the envelope.

## Create a short URL

```http
POST /v1/generate
Authorization: Basic Base64(username:password)
Content-Type: application/json
```

Request body:

```json
{
  "url": "https://example.com/a/very/long/path?query=value"
}
```

Optional fields:

```json
{
  "url": "https://example.com/a/very/long/path?query=value",
  "custom_code": "launch-2027",
  "expires_at": 1798761600
}
```

| Field | Type | Required | Rules |
| --- | --- | --- | --- |
| `url` | string | yes | Absolute `http`/`https` URL, max 1,024 chars. |
| `custom_code` | string | no | 4–64 chars. Starts with a letter or digit, then letters, digits, `-`, or `_`. Reserved names are rejected. Omit to generate a code. |
| `expires_at` | integer | no | Unix epoch in seconds. Must be in the future and at most 30 days from now. Omit to use `URL_TTL_DAYS` (30 by default). |

Custom codes are reachable on both redirect routes, including the share format
`GET /:id`. Reserved names (case-insensitive) are rejected so short codes never
shadow service routes or future API paths: `health`, `metrics`, `v1`, `api`,
`assets`, `favicon.ico`, `robots.txt`.

### Success — `200 OK`

```json
{
  "success": true,
  "data": {
    "short_url": "http://localhost:8080/aB12Z9"
  }
}
```

The short URL is built from `PUBLIC_BASE_URL` and the generated or custom code.
It expires at `expires_at` when provided, otherwise 30 days after creation by
default (`URL_TTL_DAYS=30`). The response envelope stays
`{success:true,data:{short_url}}`.

### Unauthorized — `401`

```json
{
  "success": false,
  "errors": [
    {
      "code": "900401",
      "entity": "auth",
      "cause": "Unauthorized"
    }
  ]
}
```

### Invalid URL — `400`

Returned when the URL is present but cannot be used.

```json
{
  "success": false,
  "errors": [
    {
      "code": "900400",
      "entity": "url",
      "cause": "Invalid url format"
    }
  ]
}
```

### Missing field — `400`

Returned when `url` is missing, `null`, or blank.

```json
{
  "success": false,
  "errors": [
    {
      "code": "901400",
      "entity": "url",
      "cause": "Missing mandatory field"
    }
  ]
}
```

### Invalid expiry — `400`

Returned when `expires_at` is not a valid integer, is not in the future, or is
more than 30 days from now.

```json
{
  "success": false,
  "errors": [
    {
      "code": "900400",
      "entity": "expires_at",
      "cause": "Expiry time must be in the future"
    }
  ]
}
```

| Cause | When |
| --- | --- |
| `Invalid expiry time` | Value is not an integer epoch in seconds. |
| `Expiry time must be in the future` | Value is at or before the current time. |
| `Expiry time cannot exceed 30 days` | Value is more than 30 days from now. |

### Invalid custom code — `400`

Returned when `custom_code` fails format rules or uses a reserved name.

```json
{
  "success": false,
  "errors": [
    {
      "code": "900400",
      "entity": "short_code",
      "cause": "Invalid custom short code"
    }
  ]
}
```

### Custom code taken — `409`

Returned when a requested `custom_code` already exists. Generated codes still
retry automatically and never return this error.

```json
{
  "success": false,
  "errors": [
    {
      "code": "900409",
      "entity": "short_code",
      "cause": "Custom short code already in use"
    }
  ]
}
```

### Validation rules

| Rule | Result |
| --- | --- |
| `url` absent, `null`, or whitespace | `901400` (entity `url`) |
| Body is empty or malformed JSON | `900400` (entity `url`) |
| Scheme is not `http` / `https` | `900400` (entity `url`) |
| No host | `900400` (entity `url`) |
| URL contains user-info (`user:pass@host`) | `900400` (entity `url`) |
| URL longer than 1,024 characters | `900400` (entity `url`) |
| `expires_at` not an integer epoch | `900400` (entity `expires_at`, `Invalid expiry time`) |
| `expires_at` present or past | `900400` (entity `expires_at`, `Expiry time must be in the future`) |
| `expires_at` more than 30 days ahead | `900400` (entity `expires_at`, `Expiry time cannot exceed 30 days`) |
| `custom_code` shorter than 4 or longer than 64 chars | `900400` (entity `short_code`, `Invalid custom short code`) |
| `custom_code` has disallowed characters or starts with `-` / `_` | `900400` (entity `short_code`, `Invalid custom short code`) |
| `custom_code` is a reserved name (case-insensitive) | `900400` (entity `short_code`, `Invalid custom short code`) |
| `custom_code` already in use | `409` `900409` (entity `short_code`, `Custom short code already in use`) |

The destination must be an absolute HTTP(S) URL. `ftp:`, `javascript:`, `data:`,
and relative paths are rejected.

## Redirect

Canonical endpoint:

```http
GET /v1/short-url/:id
```

Share format:

```http
GET /:id
```

Both routes behave identically.

### Success — `302 Found`

```http
HTTP/1.1 302 Found
Location: https://example.com/a/very/long/path?query=value
Cache-Control: no-store
```

`302` is used instead of `301` because short links expire. A permanent redirect
could be cached by a browser indefinitely.

### Not found or expired — `404`

```json
{
  "success": false,
  "errors": [
    {
      "code": "900404",
      "entity": "url",
      "cause": "Short url not found or expired"
    }
  ]
}
```

Expiry is evaluated as `expires_at > NOW()`. A code at the exact expiry boundary
is treated as expired.

## Health

```http
GET /health
```

`200` when PostgreSQL is reachable:

```json
{
  "status": "UP",
  "database": "UP",
  "cache": "UP"
}
```

If Redis is down but PostgreSQL is up, the service is still able to redirect:

```json
{
  "status": "DEGRADED",
  "database": "UP",
  "cache": "DOWN"
}
```

If PostgreSQL is down, the response is `503`:

```json
{
  "status": "DOWN",
  "database": "DOWN",
  "cache": "UP"
}
```

## Error codes

| Code | HTTP | Entity | Meaning |
| --- | ---: | --- | --- |
| `900400` | 400 | `url` | Invalid URL format or malformed JSON. |
| `901400` | 400 | `url` | Mandatory `url` field is missing/blank. |
| `900401` | 401 | `auth` | Missing or incorrect Basic credentials. |
| `900404` | 404 | `url` | Code is unknown or expired. |
| `900404` | 404 | `route` | Unknown route (JSON 404). |
| `900409` | 409 | `short_code` | Requested custom short code is already taken. |
| `900500` | 500 | `internal` | Unhandled server error. |

Error `entity` values are limited to fixed, low-cardinality names (`url`,
`auth`, `route`, `expires_at`, `short_code`, `internal`) so metrics tags stay
safe. Never echo user input in `entity` or `cause`.

## CORS

The API allows the configured browser origin (`CORS_ALLOWED_ORIGIN`, default
`http://localhost:3000`) with:

- `GET, POST, OPTIONS`
- `Authorization, Content-Type`
- `Access-Control-Max-Age: 86400`

Preflight `OPTIONS` requests are answered with `204` and do not require auth.

## cURL examples

Generate:

```bash
curl -i -u <username>:<password> \
  -H 'Content-Type: application/json' \
  -d '{"url":"https://example.com/a/very/long/path"}' \
  http://localhost:8080/v1/generate
```

Generate with custom code and expiry (pick an `expires_at` in the next 30 days):

```bash
curl -i -u <username>:<password> \
  -H 'Content-Type: application/json' \
  -d '{"url":"https://example.com/a/very/long/path","custom_code":"launch-2027","expires_at":1798761600}' \
  http://localhost:8080/v1/generate
```

Redirect without following:

```bash
curl -i http://localhost:8080/aB12Z9
```

Follow the redirect:

```bash
curl -L http://localhost:8080/aB12Z9
```

Health:

```bash
curl -s http://localhost:8080/health
```

## Response headers

| Header | When | Value |
| --- | --- | --- |
| `Content-Type` | JSON responses | `application/json` |
| `Location` | `302` | Destination URL |
| `Cache-Control` | Redirect / 404 | `no-store` |
| `WWW-Authenticate` | `401` | `Basic realm="url-shortener"` |
| `Access-Control-Allow-Origin` | All | Configured UI origin |

## Out of scope in v1

- Pagination/list endpoints
- Link deletion or editing
- Click analytics
- API-key authentication
- Idempotency keys
- Rate limiting
