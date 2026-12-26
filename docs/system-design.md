# RFC-0001: URL Shortener Service

| Field | Value |
| --- | --- |
| RFC | 0001 |
| Title | URL Shortener Service |
| Status | Accepted for local implementation |
| Author | Ananda Aransa with opencode|
| Created | 2026-12-02 |
| Last updated | 2026-12-02 |
| Related | [API contract](./api.md), [Operations runbook](./operations.md) |
| Implementation | `backend/` (Spark Java), `frontend/` (React), `docker-compose.yml` |

## 1. Summary

This RFC describes a URL shortener that turns a long HTTP(S) URL into a short,
random, Base62 link of the form `{host}/{code}`. A link expires 30 days after it
is created. Redirects are public and return HTTP `302` with the destination in
the `Location` header. Link creation is protected by HTTP Basic authentication.

The implementation is deliberately small and operationally explicit:

- Spark Java for the HTTP API.
- JDBI SqlObject repositories, no ORM.
- PostgreSQL as the source of truth.
- Redis as a cache-aside layer for redirects.
- Flyway for schema migrations.
- React + Vite for a local UI.
- Docker Compose for a one-command local environment.

## 2. Motivation

A URL shortener is a small system with a deceptively sharp read/write asymmetry.
The system must be correct at the expiry boundary, fast on redirects, resistant to
short-code collisions, and honest about what happens when Redis is unavailable.

This document records the design decisions, the capacity model, the failure
modes, and the parts that are intentionally out of scope for the first version.

## 3. Goals and non-goals

### 3.1 Goals

1. Generate a unique short URL for a valid absolute HTTP(S) URL.
2. Give every short URL a default lifetime of 30 days.
3. Redirect a browser from the short URL to the original URL.
4. Keep redirect latency low; Redis should absorb the read-heavy traffic.
5. Keep PostgreSQL authoritative and enforce uniqueness in the database.
6. Make the code easy to run locally and easy to reason about in production.
7. Provide a clean API error envelope with stable codes.

### 3.2 Non-goals (v1)

- User accounts, teams, roles, and multi-tenancy.
- Custom domains and branded short links.
- Click analytics, referrers, geography, or conversion tracking.
- QR codes, link editing, link deletion by end users, and bulk import.
- OAuth2, API-key rotation, or a full identity provider.
- Multi-region active-active writes.
- Malware/phishing reputation scanning.

## 4. Requirements

### 4.1 Functional requirements

| ID | Requirement |
| --- | --- |
| FR-1 | A user can generate a unique short URL by submitting an original URL. |
| FR-2 | A short URL expires 30 days after creation by default. |
| FR-3 | Visiting a short URL redirects the browser to the original URL. |
| FR-4 | The write endpoint requires HTTP Basic authentication. |
| FR-5 | Invalid or missing URLs return the documented error envelope. |
| FR-6 | Expired or unknown short codes return `404`. |

### 4.2 Non-functional requirements

| ID | Requirement | Implementation target |
| --- | --- | --- |
| NFR-1 | Handle a read:write ratio of 50:1. | Cache-aside redirects; PostgreSQL writes only on creation. |
| NFR-2 | Read throughput of 300 rpm as stated. | 5 read req/s average; capacity model covers the larger implied load. |
| NFR-3 | Very low latency, p99 1,000 ms as stated. | Interpreted as a ceiling; design target is p99 ≤ 100 ms. |
| NFR-4 | Data retention of 1 month. | `expires_at = created_at + 30 days`; hourly batched cleanup. |
| NFR-5 | Unique short URLs. | Random 6-char Base62 code + unique database index + retry. |
| NFR-6 | Locally runnable. | Docker Compose starts UI, API, PostgreSQL, and Redis. |

### 4.3 Requirement reconciliation

The brief contains two different traffic intensities. This is worth making
explicit rather than hiding in a formula.

| Signal in the brief | What it implies |
| --- | --- |
| `read = 300 rpm` | 5 reads/s. |
| `read:write = 50:1` | 6 writes/min = 0.1 writes/s. |
| `6 * 60 * 60 * 24 = 518,400` | This uses **6 writes per second**, not 6 per minute. |
| `~500k/day * 30 = 15M/month` | This matches the 6 writes/s interpretation. |

So the brief's formulas imply:

- 6 writes/s = 360 writes/min.
- 300 reads/s (18,000 reads/min), because 50:1 of 360 writes/min is 18,000
  reads/min.
- 518,400 writes/day and 15,552,000 writes over 30 days.
- 25,920,000 reads/day and 777,600,000 reads over 30 days.

The literal "300 rpm reads" case is 60× smaller than that. We provision for the
larger interpretation so the design also survives a traffic spike or a typo in
the units. If real traffic is 300 rpm, the system is simply over-provisioned.

The latency requirement says "very low" and then "p99 -> 10000ms". A 10-second
p99 is not low latency. We treat 10,000 ms as a hard ceiling and adopt a much
tighter SLO: **p99 ≤ 100 ms** for redirects, **p99 ≤ 250 ms** for writes. The
local stack should be well below those numbers.

### 4.4 Service level objectives

| SLO | Target | Measurement |
| --- | --- | --- |
| Redirect availability | 99.9% monthly | Non-5xx responses / total redirects |
| Redirect latency | p99 ≤ 100 ms | Server-side histogram |
| Generate latency | p99 ≤ 250 ms | Server-side histogram |
| Cache hit ratio | ≥ 90% steady state | Redis hits / cache lookups |
| Data durability | No acknowledged write loss | PostgreSQL synchronous commit |
| Expiry correctness | No active redirect after `expires_at` | DB predicate + cache TTL |

## 5. High-level architecture

The requested high-level shape is intentionally simple. PostgreSQL is the system
of record; Redis is an optimization.

```mermaid
flowchart LR
    UI["React UI"] --> API["Backend<br/>Spark Java"]
    API --> DB[("PostgreSQL")]
    API -.->|"cache-aside"| R[("Redis")]
    U["Browser"] -->|"GET /{code}"| API
    API -.->|"302 Location"| U
```

A more complete container view:

```mermaid
flowchart TB
    subgraph Browser["Browser"]
        UI["React UI<br/>nginx :3000"]
        LINK["Short link click<br/>GET /{code}"]
    end

    subgraph API["Spark API :8080"]
        AUTH["Basic auth filter<br/>POST only"]
        ROUTES["Routes<br/>/v1/generate<br/>/v1/short-url/:id<br/>/:id"]
        SERVICE["UrlService<br/>validation, expiry, retry"]
        REPO["UrlPersistence<br/>JDBI SqlObject"]
        CACHE["CacheStore<br/>Redis adapter"]
    end

    DB[("PostgreSQL<br/>urls table")]
    REDIS[("Redis<br/>url:{code}")]

    UI -->|"POST /v1/generate"| AUTH
    AUTH --> ROUTES
    ROUTES --> SERVICE
    SERVICE --> REPO --> DB
    SERVICE --> CACHE --> REDIS
    LINK --> ROUTES
    SERVICE -.->|"302 Location"| LINK
```

### 5.1 Component responsibilities

| Component | Responsibility | Does not own |
| --- | --- | --- |
| React UI | Collect URL and credentials, show result and recent links. | Persistence, expiry, redirect logic. |
| Auth filter | Validate `Authorization: Basic ...` for writes. | User management. |
| Routes / controllers | HTTP status codes, JSON envelopes, headers. | SQL or cache policy. |
| `UrlService` | Validation, 30-day expiry, collision retry, cache orchestration. | HTTP or Redis details. |
| `UrlPersistence` | Repository calls with try/catch translation. | Business policy. |
| `UrlRepository` | SQL declared as JDBI SqlObject methods. | Connection lifecycle. |
| `RedisCacheStore` | Best-effort GET/SETEX/DEL with TTL. | Source-of-truth decisions. |
| PostgreSQL | Durable rows, unique constraint, expiry predicate. | Caching. |
| Redis | Fast lookup of hot short codes. | Durability. |

### 5.2 Runtime wiring

The code follows the requested start-up chain:

```text
App.main()
  -> AppConfig.fromEnvironment()
  -> ServerFactory.create(config)
       -> HikariDataSource
       -> Flyway migrate
       -> Jdbi + SqlObjectPlugin
       -> RedisCacheStore
       -> UrlPersistence -> UrlService -> URL/Health controllers
  -> Server.start()       // Spark routes and filters
```

`ServerFactory` is the composition root. `Server` is the HTTP layer. `App` is only
an entry point and shutdown hook.

## 6. Request flows

### 6.1 Create a short URL

```mermaid
sequenceDiagram
    autonumber
    actor U as User
    participant UI as React UI
    participant API as Spark API
    participant DB as PostgreSQL
    participant R as Redis

    U->>UI: Paste long URL and submit
    UI->>API: POST /v1/generate with Basic auth
    API->>API: Validate mandatory field and URL format
    loop Up to SHORT_CODE_MAX_ATTEMPTS (5)
        API->>API: Generate random 6-char Base62 code
        API->>DB: INSERT INTO urls
        alt unique index accepts row
            DB-->>API: inserted
        else SQLSTATE 23505
            DB-->>API: collision
        end
    end
    API->>R: SETEX url:{code} 30 days
    API-->>UI: 200 {"success":true,"data":{"short_url":"..."}}
    UI-->>U: Show copy/open actions
```

Important ordering:

1. Validate before touching the database.
2. Insert before caching. PostgreSQL is the source of truth.
3. A cache failure does not fail the write; the link is still valid.
4. The response is only returned after the insert commits.

### 6.2 Redirect a short URL

```mermaid
sequenceDiagram
    autonumber
    actor B as Browser
    participant API as Spark API
    participant R as Redis
    participant DB as PostgreSQL

    B->>API: GET /{code}
    API->>API: Validate Base62 shape
    API->>R: GET url:{code}

    alt cache hit
        R-->>API: destination URL
    else cache miss
        API->>DB: SELECT ... WHERE short_code = ? AND expires_at > NOW()
        alt active row
            DB-->>API: destination URL and expires_at
            API->>R: SETEX url:{code} remaining TTL
        else missing or expired
            DB-->>API: no row
            API-->>B: 404 JSON
        end
    end

    alt destination available
        API-->>B: 302 Location: destination
    end
```

The redirect response includes `Cache-Control: no-store`. This prevents a browser
from keeping a stale `302` past the link's expiry. The `302` status is intentional:
the target can change policy or expire, and `302` is not cached as a permanent
redirect.

### 6.3 Collision handling

Random codes are not collision-free by construction. The database unique index is
the arbiter.

```mermaid
flowchart TD
    A["Generate random Base62 code"] --> B["INSERT INTO urls"]
    B -->|"unique"| C["SETEX cache; return short URL"]
    B -->|"SQLSTATE 23505"| D{"Attempts remaining?"}
    D -->|"yes"| A
    D -->|"no"| E["Throw ShortCodeGenerationException<br/>API returns 500"]
```

At the expected volume, collisions are rare enough that five attempts are far
more than sufficient. See [§9](#9-short-code-generation) for the math.

### 6.4 Expiry lifecycle

```mermaid
stateDiagram-v2
    [*] --> Active: POST /v1/generate
    Active --> Active: GET /{code} -> 302
    Active --> Expired: now >= expires_at
    Expired --> NotFound: GET /{code} -> 404
    Expired --> [*]: cleanup job deletes row
    Active --> [*]: manual retention delete
```

Expiry is enforced in two independent places:

1. The SQL predicate `expires_at > NOW()` on every cache miss.
2. The Redis TTL, which is set to the remaining lifetime and cannot exceed
   `expires_at`.

Redis can therefore never serve a link past the database expiry boundary, even
if a cleanup job is late.

## 7. API design

The full request/response contract lives in [api.md](./api.md). This section
records the design decisions.

### 7.1 Conventions

- Base URL (local): `http://localhost:8080`.
- JSON request and response bodies use `Content-Type: application/json`.
- Auth is HTTP Basic: `Authorization: Basic Base64(username:password)`.
- The error envelope is stable:
  `{"success":false,"errors":[{"code":"...","entity":"...","cause":"..."}]}`.
- Short links are `{PUBLIC_BASE_URL}/{code}`; the database stores only `code`.
- Redirects are public. Browsers cannot attach a custom `Authorization` header to
  a normal link click.
- CORS allows the configured UI origin (`http://localhost:3000` by default).

### 7.2 Endpoints

| Method | Path | Auth | Purpose |
| --- | --- | --- | --- |
| `POST` | `/v1/generate` | Basic | Create a short URL. |
| `GET` | `/v1/short-url/:id` | Public | Canonical redirect endpoint. |
| `GET` | `/:id` | Public | Share format `{host}/{code}`. |
| `GET` | `/health` | Public | Liveness/readiness summary. |

### 7.3 Error codes

| HTTP | Code | Entity | Cause |
| --- | --- | --- | --- |
| 400 | `900400` | `url` | `Invalid url format` |
| 400 | `901400` | `url` | `Missing mandatory field` |
| 401 | `900401` | `auth` | `Unauthorized` |
| 404 | `900404` | `url` | `Short url not found or expired` |
| 500 | `900500` | `internal` | `Internal server error` |

`900404` is returned as JSON for an expired or unknown code. A successful redirect
has no body; it is only `302` plus `Location`.

### 7.4 Success and failure examples

Create:

```http
POST /v1/generate HTTP/1.1
Authorization: Basic YWRtaW46YWRtaW4=
Content-Type: application/json

{"url":"https://example.com/a/very/long/path"}
```

```json
{
  "success": true,
  "data": {
    "short_url": "http://localhost:8080/aB12Z9"
  }
}
```

Redirect:

```http
GET /aB12Z9 HTTP/1.1
```

```http
HTTP/1.1 302 Found
Location: https://example.com/a/very/long/path
Cache-Control: no-store
```

### 7.5 Validation rules

- `url` is mandatory; blank, `null`, or a missing body field yields `901400`.
- The value must parse as an absolute URI.
- Scheme must be `http` or `https`, case-insensitive.
- A host is required.
- User-info (`user:pass@host`) is rejected to avoid credential leakage.
- Maximum length is 1,024 characters, matching the database column.
- Unknown JSON fields are ignored for forward compatibility.
- Malformed JSON returns `900400` (the URL is not usable).

## 8. Data model

### 8.1 Entity relationship

```mermaid
erDiagram
    URLS {
        bigint id PK
        varchar short_code UK
        varchar actual_url
        timestamptz created_at
        timestamptz expires_at
    }
```

v1 has one table. There is intentionally no `users`, `clicks`, or `domains` table.

### 8.2 Schema

```sql
CREATE TABLE urls (
    id          BIGSERIAL     PRIMARY KEY,
    short_code  VARCHAR(6)    NOT NULL,
    actual_url  VARCHAR(1024) NOT NULL,
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    expires_at  TIMESTAMPTZ   NOT NULL,
    CONSTRAINT chk_urls_short_code
        CHECK (short_code ~ '^[0-9A-Za-z]{4,6}$'),
    CONSTRAINT chk_urls_actual_url
        CHECK (actual_url ~ '^https?://'),
    CONSTRAINT chk_urls_expiry
        CHECK (expires_at > created_at)
);

CREATE UNIQUE INDEX idx_urls_short_code ON urls (short_code);
CREATE INDEX idx_urls_expires_at ON urls (expires_at);
```

The Flyway migration is
[`V1__create_urls.sql`](../backend/src/main/resources/db/migration/V1__create_urls.sql).

### 8.3 Design choices

| Choice | Reason |
| --- | --- |
| `BIGSERIAL` instead of `INT` | 15 M rows fits `INT`, but 64-bit avoids a future migration and costs little. |
| Store `short_code`, not the full short URL | The public host can change without rewriting rows. |
| Unique index on `short_code` | Correctness under concurrency; also the hot lookup path. |
| Index on `expires_at` | Makes batched retention deletes predictable. |
| `TIMESTAMPTZ` | Absolute instants; avoids timezone drift between app and database. |
| No index on `actual_url` | Never queried in the redirect path. |
| No `status` column | Expiry is derived from `expires_at`; fewer states to keep in sync. |
| No de-duplication of long URLs | Two submissions create two codes; simpler and allows independent expiry. |

### 8.4 Retention

- Default lifetime: 30 days.
- Cleanup runs every 60 minutes by default.
- Each run deletes at most 100 batches of `CLEANUP_BATCH_SIZE` rows (default
  1,000 per batch, 100,000 per run).
- Deletes use `WHERE expires_at <= NOW()` and an `ORDER BY expires_at LIMIT`
  subquery so a large table does not hold a long lock.
- Redis entries expire by TTL, so cleanup does not need to know their keys.
- If cleanup is disabled or fails, reads remain correct; only disk usage grows.

## 9. Short code generation

### 9.1 Alphabet and space

Base62 alphabet: `0-9`, `A-Z`, `a-z` (62 symbols).

```text
62^6 = 56,800,235,584 possible codes (~56.8 billion)
```

Random generation is used rather than encoding the auto-increment id:

| Approach | Pros | Cons |
| --- | --- | --- |
| Random Base62 (chosen) | Non-enumerable; no central key service; simple. | Must handle collisions; codes are not sortable. |
| Base62 of sequential id | No collisions; compact. | Trivially enumerable; leaks volume; needs a consistent id. |
| Pre-generated key service | No insert-time collision check. | Extra stateful service and complexity. |

### 9.2 Collision probability

At the conservative volume of 15.5 M active links (one month of 6 writes/s):

```text
occupancy = 15,500,000 / 56,800,235,584 ≈ 0.0273%
new-code collision chance ≈ 1 in 3,665
expected collisions per month ≈ n² / (2N) ≈ 2,114
```

That sounds large in absolute terms, but each collision is a retry, not an error.
At the end of the month the expected retry rate is about 6 per hour at 6 writes/s.
Five attempts reduce the probability of a failed generation to roughly
`(0.000273)^5`, which is negligible. The unique index is the only correctness
guard; application code never assumes a code is free.

Long-term, if retention grows to a year (≈189 M active codes), switch to 7
characters (`62^7 ≈ 3.5 trillion`) or a key-generation service. The column is
`VARCHAR(6)` today, so that is a deliberate migration, not a config-only change.

### 9.3 Generation algorithm

```text
for attempt in 1..5:
    code = 6 random chars from Base62 using SecureRandom
    try:
        INSERT INTO urls (short_code, actual_url, created_at, expires_at)
    catch unique violation (SQLSTATE 23505):
        continue
    cache.set(url:{code}, actual_url, ttl=30d)
    return "{publicBaseUrl}/{code}"
raise 500 after all attempts
```

`SecureRandom` is used instead of `Math.random()` because non-enumerable codes are
a small but real abuse-control measure. At the target write rate it is not a
throughput bottleneck.

## 10. Caching

### 10.1 Redis contract

| Item | Value |
| --- | --- |
| Key | `url:{short_code}` |
| Value | Destination URL |
| TTL on create | 30 days |
| TTL on cache fill | Remaining lifetime from `expires_at` |
| Eviction | Configured by deployment (recommended `allkeys-lru`) |
| Failure policy | Log, treat as miss, continue to PostgreSQL |

The original brief described the format as `short_url_id:actual_url`. The
implementation uses the equivalent `url:{short_code}` → `actual_url`; the prefix
leaves room for future key families.

### 10.2 Cache-aside flow

```mermaid
flowchart TD
    A["Resolve short code"] --> B["GET url:{code}"]
    B --> C{"Hit?"}
    C -->|"yes"| D["Return cached destination"]
    C -->|"no"| E["SELECT active row from PostgreSQL"]
    E --> F{"Found?"}
    F -->|"no"| G["Return 404"]
    F -->|"yes"| H["SETEX remaining TTL"]
    H --> D
```

The cache is **not** written through on reads. PostgreSQL remains authoritative.
On generation, the cache is populated after the insert for read-your-write
behaviour. If the cache write fails, the next redirect falls back to the database.

### 10.3 Cache failure behaviour

```mermaid
flowchart TD
    R["GET /{code}"] --> A{"Redis reachable?"}
    A -->|"yes"| B{"Cache hit?"}
    A -->|"no, bounded by 250 ms"| D["Log warning; skip cache"]
    B -->|"yes"| E["302 Location"]
    B -->|"no"| D
    D --> F["SELECT from PostgreSQL"]
    F --> G{"Active row?"}
    G -->|"yes"| H["Best-effort cache fill"]
    H --> E
    G -->|"no"| I["404"]
```

Redis is an optimization, not a dependency. The cache adapter bounds connection
and socket waits at `REDIS_TIMEOUT_MS` (default 250 ms) and swallows Redis errors.
This keeps a cache outage from turning into a redirect outage. The trade-off is
that a sustained outage increases both latency and database load; the operations
runbook covers alerting and a circuit breaker as a production follow-up.

### 10.4 Cache risks

| Risk | Mitigation |
| --- | --- |
| Stale value after early DB deletion | No delete API in v1; TTL always ≤ database expiry. Add explicit eviction if deletion is added. |
| Stampede on a cold key | At 300 rpm the probability is low; a single-flight/Redis lock is a future option. |
| Penetration with random invalid codes | Validate the code shape before Redis/DB. Add rate limiting at the edge for sustained abuse. |
| Avalanche after Redis restart | Cache is optional; PostgreSQL absorbs the load. Warm hot keys if needed. |
| Hot key (viral link) | Redis handles it; add a local near-cache or CDN in production if needed. |
| Memory exhaustion | Use `allkeys-lru` and a finite `maxmemory`; monitor hit ratio and evictions. |

## 11. Capacity and envelope estimation

### 11.1 Traffic

| Metric | Literal brief | Implied by 518,400 writes/day | Provisioned |
| --- | ---: | ---: | ---: |
| Reads / minute | 300 | 18,000 | 18,000 |
| Reads / second (average) | 5 | 300 | 300 |
| Writes / minute | 6 | 360 | 360 |
| Writes / second (average) | 0.1 | 6 | 6 |
| Reads / day | 432,000 | 25,920,000 | 25.9 M |
| Writes / day | 8,640 | 518,400 | 518.4 K |
| Writes / 30 days | 259,200 | 15,552,000 | 15.5 M |
| Reads / 30 days | 12,960,000 | 777,600,000 | 777.6 M |
| Peak factor | — | — | 3× average |

The design is sized for the right-hand column. At 5 reads/s (the literal brief),
the system is heavily over-provisioned, which is acceptable for a local project
and safer if the traffic estimate changes.

### 11.2 Storage

Assumptions: one URL averages 1 KB, 15.5 M rows retained.

| Item | Estimate |
| --- | ---: |
| URL payload | 15.5 GB |
| Row overhead (id, code, timestamps, tuple header) | ~1.0 GB |
| Unique index on `short_code` | ~0.5 GB |
| Index on `expires_at` | ~0.5 GB |
| WAL, bloat, autovacuum headroom (30%) | ~5.0 GB |
| **Provisioned PostgreSQL volume** | **~25 GB** |

If the literal 259 K writes/month is the real load, steady-state storage is
roughly 0.4 GB including overhead. The schema does not need to change either way.

### 11.3 Redis memory

| Strategy | Memory |
| --- | ---: |
| Cache every active link (15.5 M × ~1.1 KB) | ~17 GB |
| Recommended: hot-set LRU | 2–4 GB |

At the expected skew, a 2–4 GB LRU cache should cover the hot set comfortably.
Redis is not required to hold the entire dataset; a miss is a bounded PostgreSQL
lookup.

### 11.4 Database load and connection pool

- With a 95% cache hit ratio at 300 reads/s, PostgreSQL sees about 15 redirect
  reads/s plus 6 writes/s.
- A Hikari pool of 10 connections is sufficient for that load.
- If Redis is down, PostgreSQL sees 300 reads/s. A single small instance can
  still handle short indexed lookups, but latency rises. This is the intended
  graceful-degradation mode.
- The unique index lookup is O(log n) and returns at most one row.

### 11.5 Latency budget

Target: redirect p99 ≤ 100 ms on a cache hit.

| Stage | Budget |
| --- | ---: |
| Client ↔ edge / TLS | 10–20 ms |
| Spark routing and validation | 1–3 ms |
| Redis GET | 1–3 ms |
| Serialization / headers | < 1 ms |
| **Cache-hit total** | **< 30 ms typical** |
| PostgreSQL indexed SELECT (cache miss) | 5–20 ms |
| **Cache-miss total** | **< 60 ms typical** |

The stated 10,000 ms p99 is 100× looser than the target. The implementation does
not add artificial latency, and the API integration test verifies the end-to-end
redirect path.

### 11.6 Bandwidth

A `302` response is a few hundred bytes. At 300 reads/s, response bandwidth is
well under 1 MB/s. The write path at 6 writes/s carries roughly 6 KB/s of URL
payload. Bandwidth is not a constraint at this scale.

## 12. Consistency and correctness

| Concern | Decision |
| --- | --- |
| Unique code | PostgreSQL unique index; application retries on `23505`. |
| Read-after-write | Insert commits, then cache is populated; a cache failure still leaves the DB readable. |
| Expiry | DB predicate plus cache TTL ≤ remaining lifetime. |
| Clock source | `created_at`/`expires_at` are absolute instants; cleanup and reads use database `NOW()`. |
| Duplicate long URLs | Allowed; each submission gets its own code and expiry. |
| Partial writes | A single-row insert is atomic. Cache population is best effort. |
| Retries by the client | Not idempotent; a retried generate can create a second code. An `Idempotency-Key` is future work. |
| Deletes | No delete API in v1; retention cleanup is the only delete path. |

The expiry boundary is strict: a row is active only while
`expires_at > NOW()`. A request exactly at `expires_at` gets `404`.

## 13. Reliability and failure modes

| Failure | Impact | Behaviour | Mitigation |
| --- | --- | --- | --- |
| Redis down | Higher latency and DB load | Cache miss; redirects still work | Bounded 250 ms timeout; alert; circuit breaker later. |
| Redis slow | Tail latency | Requests wait up to the configured timeout | Short timeout; monitor p99; consider circuit breaker. |
| PostgreSQL down | New links and cache misses fail | Generate returns 500; health `DOWN` | Managed HA, backups, retries at the edge. |
| API instance crash | In-flight requests fail | Stateless; restart or reschedule | Multiple replicas; idempotent GET. |
| Cache has stale row | Wrong destination until TTL | No delete API; TTL aligns with expiry | Explicit eviction if delete/edit is added. |
| Code collision | One retry needed | Generate retries up to 5 times | Unique index; alert on exhaustion. |
| Cleanup fails | Disk growth | Reads remain correct | Alert on cleanup errors and table size. |
| Disk full | Writes fail | Reads may continue | Storage alerts; retention job; volume autoscaling. |
| Clock skew | TTL could be slightly off | DB `expires_at` remains authoritative | NTP; DB-side expiry predicate. |
| Redis memory full | Evictions; lower hit ratio | More DB reads | `allkeys-lru`; capacity alerts. |

### 13.1 Startup and readiness

- Flyway runs at API startup; if the DB is unreachable, the process fails fast.
- Docker Compose waits for PostgreSQL and Redis health before starting the API.
- `/health` returns `200` when the database is reachable, `503` when it is not.
  A Redis outage yields `200` with `"status":"DEGRADED"` because redirects still
  work.
- The API is stateless and can be scaled horizontally behind a load balancer.

## 14. Security and privacy

| Area | Decision |
| --- | --- |
| Write authentication | HTTP Basic, compared in constant time. Credentials come from environment variables. |
| Transport | Local HTTP; production MUST terminate TLS and redirect HTTP to HTTPS. |
| Secret handling | `.env` for local only; production uses a secret manager. |
| Redirect input | Only absolute `http`/`https` URLs; user-info rejected; scheme allow-list prevents `javascript:` and `data:` redirects. |
| Header injection | Destination is stored and later emitted in `Location`; Java string/header APIs reject CR/LF. URL parser rejects raw control characters. |
| Enumeration | Random 6-char Base62 codes; sequential IDs are never exposed. |
| Abuse | Shorteners attract phishing/spam. Production SHOULD add rate limiting, a blocklist, and reputation scanning. |
| UI credentials | Stored in `sessionStorage` for the local demo. Production SHOULD use a backend-for-frontend or OAuth so the browser never holds long-lived Basic credentials. |
| Logging | Do not log full destination URLs in production; log short codes and hashed/redacted URLs. Current logs include the short code and expiry only. |
| CORS | One explicit configured origin, not `*`. |
| Rate limiting | Not implemented in v1; add at the edge or via a token bucket per IP/credential. |

The redirect endpoint is intentionally unauthenticated. Anyone with the short
code can redirect; the code is the bearer capability. That is the product model.

## 15. Observability

### 15.1 Logs

Current implementation logs:

- startup configuration (port, public base URL, Flyway result);
- short-code creation with expiry;
- collision retries;
- auth rejections with client IP and path;
- cleanup batch totals and failures;
- unhandled exceptions with stack traces.

Production should use structured JSON logs and avoid logging full URLs.

### 15.2 Implemented metrics

The API exposes Micrometer metrics as Prometheus text at `GET /metrics` in the
local stack. Prometheus scrapes it every 15 seconds and Grafana provisions the
**URL Shortener - API Observability** dashboard.

| Metric | Type | Why |
| --- | --- | --- |
| `http_server_requests_total{method,route,status,outcome}` | counter | Traffic and error rate. |
| `http_server_request_duration_seconds{method,route,outcome}` | histogram | p90/p95/p99 latency. |
| `http_server_failures_total{method,route,status,error_code,entity,reason}` | counter | Failure detail matching the error envelope. |
| `urlshortener_cache_requests_total{operation,result}` | counter | Hit ratio and miss rate. |
| `urlshortener_cache_request_duration_seconds{operation,result}` | histogram | Cache latency. |
| `urlshortener_cache_failures_total{operation,exception}` | counter | Redis degradation. |
| `urlshortener_db_failures_total{operation,exception}` | counter | Database failures by persistence call. |
| `urlshortener_cleanup_runs_total{result}` | counter | Retention job health. |
| `urlshortener_cleanup_deleted_total` | counter | Retention job progress. |
| `hikaricp_connections_*{pool}` | gauge/timer | Pool saturation. |
| `jvm_*`, `process_*` | various | Runtime health. |

Route labels are bounded by `HttpRoutes` (`/health`, `/metrics`,
`/v1/generate`, `/v1/short-url/:id`, `/:id`, or `unmatched`). Raw paths, short
codes, URLs, and exception messages are never used as labels. The same request
counter and latency histogram are recorded once per completed request; failure
detail is recorded once at the mapper, not-found handler, or auth filter.

### 15.3 Alerts

- Redirect 5xx rate > 0.1% for 5 minutes.
- Redirect p99 > 100 ms for 10 minutes.
- Cache hit ratio < 80% for 15 minutes.
- Redis errors > 1% of lookups for 5 minutes.
- DB pool saturation > 80% for 10 minutes.
- Cleanup errors or table size above the retention budget.
- Generate failures due to collision exhaustion (should be near zero).
- Disk usage > 80%.

### 15.4 Tracing

Add OpenTelemetry spans for `POST /v1/generate`, `GET /{code}`, Redis GET/SETEX,
and the PostgreSQL query. Propagate `traceparent` through the load balancer.

## 16. Deployment

### 16.1 Local Docker Compose

```mermaid
flowchart TB
    subgraph Host["Docker Compose host"]
        Browser["Browser"]
        Web["web<br/>nginx + React<br/>localhost:3000"]
        API["api<br/>Spark<br/>localhost:8080"]
        Redis[("redis<br/>localhost:6379")]
        PG[("postgres<br/>localhost:5432")]
        Prom["prometheus<br/>localhost:9090"]
        Graf["grafana<br/>localhost:3001"]
        Volume[("pgdata volume")]
    end

    Browser --> Web
    Browser -->|"GET /{code}"| API
    Web -->|"POST /v1/generate"| API
    API --> Redis
    API --> PG
    PG --> Volume
    Prom -->|"scrape /metrics"| API
    Graf -->|"PromQL"| Prom
```

Start:

```bash
cp .env.example .env
docker compose up --build
```

- UI: <http://localhost:3000>
- API: <http://localhost:8080>
- Health: <http://localhost:8080/health>
- Metrics: <http://localhost:8080/metrics>
- Prometheus: <http://localhost:9090>
- Grafana: <http://localhost:3001>
- Default credentials: `admin` / `admin` (change in `.env`).

The API container runs Flyway on startup. PostgreSQL data is kept in the
`pgdata` volume; Redis is intentionally ephemeral. Prometheus and Grafana
history use the `prometheus-data` and `grafana-data` volumes.

### 16.1.1 GitHub Codespaces demo

`.devcontainer/` starts the same Compose topology inside a Codespace with
Docker-in-Docker. The post-start script derives browser-facing URLs from
`CODESPACE_NAME` and `GITHUB_CODESPACES_PORT_FORWARDING_DOMAIN`, writes them to
`.env`, and shortens demo retention:

| Variable | Demo value |
| --- | --- |
| `PUBLIC_BASE_URL` | `https://<codespace>-8080.<domain>` |
| `CORS_ALLOWED_ORIGIN` | `https://<codespace>-3000.<domain>` |
| `URL_TTL_DAYS` | `3` |
| `CLEANUP_INTERVAL_MINUTES` | `15` |

Ports `3000` and `8080` are public so the UI can call the API and the demo can
be shared. This environment is for review and demos; it is not a production
deployment. Data survives stop/resume, but it is not durable: rebuilding the dev
container or deleting the codespace can remove it. See
[operations.md §13](./operations.md#13-github-codespaces-demo).

### 16.2 Production topology

```mermaid
flowchart LR
    B["Browsers"] --> CDN["CDN / WAF / TLS"]
    CDN --> LB["Load balancer"]
    LB --> A1["API replica 1"]
    LB --> A2["API replica 2"]
    LB --> A3["API replica N"]
    A1 --> R[("Redis primary + replica")]
    A2 --> R
    A3 --> R
    A1 --> PG[("PostgreSQL primary")]
    A2 --> PG
    A3 --> PG
    PG --> RR[("Read replica / backups")]
    A1 -.-> O["Logs, metrics, traces"]
    A2 -.-> O
    A3 -.-> O
```

- API: stateless containers, 3+ replicas, HPA on CPU/RPS.
- PostgreSQL: managed HA with point-in-time recovery, 7–30 day backups.
- Redis: managed/cluster with replica and `allkeys-lru`.
- Edge: TLS, WAF, rate limiting, request size limits.
- CDN/edge redirects are a future optimization if a small set of links becomes
  extremely hot; they must respect expiry and invalidation.
- Flyway can run as a separate one-shot job for controlled releases. Running it
  at API startup is acceptable because Flyway takes a database lock.
- Retention cleanup should run as a single worker in production to avoid
  duplicate scans across replicas.

## 17. Testing strategy

### 17.1 Implemented tests

| Layer | Coverage |
| --- | --- |
| Unit | Base62 generation, short-code validation, URL validation and error codes. |
| Metrics | Instrumentation counters/histograms, route normalization, registry binders, cache hit/miss instrumentation. |
| Repository | JDBI SqlObject insert/find/expiry/delete against H2 in PostgreSQL mode, including `Instant` bindings and row mapping. |
| API integration | Spark routes, auth filter, generate, redirect, 404 for expired/unknown, health, `/metrics`, request and failure instrumentation. |
| End-to-end | Testcontainers PostgreSQL + Redis, Flyway, cache hit/miss, health, redirects, and exported Prometheus families. |

Run:

```bash
cd backend
./gradlew test
```

The API integration test starts Spark on port `18080` with an H2 database and an
in-memory cache, then exercises real HTTP requests with `java.net.http.HttpClient`.

### 17.2 Recommended additional tests

- Testcontainers integration against real PostgreSQL and Redis.
- Flyway migration test against PostgreSQL 16.
- Load test with k6: 300 rpm baseline, 10× spike, p99 assertion.
- Chaos test: stop Redis and confirm redirects still succeed; stop PostgreSQL and
  confirm health flips to 503.
- Expiry test with a controllable clock.
- Security tests: CR/LF in URL, `javascript:`, credentials in URL, huge body,
  invalid Base62 path, auth timing.
- Browser test for copy/open/recent links.

## 18. Trade-offs and alternatives

| Decision | Chosen | Alternative | Why |
| --- | --- | --- | --- |
| Primary store | PostgreSQL | DynamoDB/Cassandra | Relational constraints, unique index, easy local run, enough scale. |
| Code generation | Random Base62 + unique index | Sequential ID encoded in Base62 | Random resists enumeration; collisions are cheap to retry. |
| Redirect status | `302` | `301` | `301` is cached permanently by browsers and ignores expiry/analytics. |
| Cache pattern | Cache-aside | Write-through | Simpler; DB is authoritative; stale TTL is acceptable. |
| Cache failure | Degrade to DB | Fail the request | Redirects should keep working during a cache outage. |
| Auth | Basic | OAuth2/API keys | Meets the brief and is trivial to run locally; production should upgrade. |
| Architecture | Modular monolith | Microservices | One small service; no operational reason to split. |
| Expiry | Absolute `expires_at` | TTL-only in Redis | Survives cache flushes and enforces correctness in the DB. |
| ID type | `BIGSERIAL` | `INT` | Future-proof for growth; negligible overhead. |

## 19. Future work

1. Add an `Idempotency-Key` header to avoid duplicate links on retry.
2. Add optional per-link TTL and custom aliases.
3. Add link editing/deletion with explicit cache eviction.
4. Add click analytics asynchronously (queue/worker) so redirects stay fast.
5. Add rate limiting and abuse/phishing blocklists.
6. Add OAuth2/API keys and per-user quotas.
7. Add a local near-cache for hot keys and CDN/edge redirects.
8. Add structured logs, metrics, and tracing.
9. Add Testcontainers integration tests and a k6 load-test profile.
10. Add a single-flight cache fill to prevent stampedes at very high QPS.

## 20. Open questions

1. Is the read target really 300 rpm, or 300 rps as implied by the write math?
2. Is the p99 target 10,000 ms or 100 ms? This RFC assumes 100 ms.
3. What identity provider and tenancy model should production use?
4. Are custom domains/branded links required?
5. What is the legal retention/deletion policy for URLs and logs?
6. Should duplicate submissions of the same URL reuse an existing code?
7. Is click analytics required, and what is the acceptable redirect overhead?
8. Should the system block known phishing/malware domains at creation time?

## 21. Decision log

| Date | Decision | Rationale |
| --- | --- | --- |
| 2026-12-02 | PostgreSQL as source of truth | Unique constraint, durability, simple local setup. |
| 2026-12-02 | Redis cache-aside | Read-heavy workload, graceful degradation. |
| 2026-12-02 | 6-char random Base62 | ~56.8 B codes, non-enumerable, simple. |
| 2026-12-02 | 30-day expiry enforced in DB | Correctness independent of cache state. |
| 2026-12-02 | `302` redirects | Expiry and future analytics. |
| 2026-12-02 | Spark + JDBI, no ORM | Direct SQL, explicit mapping, small footprint. |
| 2026-12-02 | Flyway at startup | One migration path for local and production. |
| 2026-12-02 | Basic auth for writes | Matches the contract and is easy to demo. |

## Appendix A: Configuration

| Environment variable | Default | Purpose |
| --- | --- | --- |
| `PORT` | `8080` | API listen port. |
| `DB_URL` | `jdbc:postgresql://localhost:5432/urlshortener` | JDBC URL. |
| `DB_USER` | `urlshortener` | Database user. |
| `DB_PASSWORD` | `urlshortener` | Database password. |
| `DB_POOL_SIZE` | `10` | Hikari maximum pool size. |
| `REDIS_HOST` | `localhost` | Redis host. |
| `REDIS_PORT` | `6379` | Redis port. |
| `REDIS_PASSWORD` | empty | Optional Redis password. |
| `REDIS_TIMEOUT_MS` | `250` | Connection/socket/pool wait bound. |
| `BASIC_AUTH_USERNAME` | `admin` | Write endpoint username. |
| `BASIC_AUTH_PASSWORD` | `admin` | Write endpoint password. |
| `PUBLIC_BASE_URL` | `http://localhost:8080` | Prefix used to build `short_url`. |
| `URL_TTL_DAYS` | `30` | Default link lifetime. |
| `CORS_ALLOWED_ORIGIN` | `http://localhost:3000` | Browser origin allowed to call the API. |
| `CLEANUP_ENABLED` | `true` | Enable expired-row cleanup. |
| `CLEANUP_INTERVAL_MINUTES` | `60` | Cleanup period. |
| `CLEANUP_BATCH_SIZE` | `1000` | Rows per delete batch. |
| `SHORT_CODE_LENGTH` | `6` | Generated code length (4–6; schema is `VARCHAR(6)`). |
| `SHORT_CODE_MAX_ATTEMPTS` | `5` | Collision retry limit. |
| `REDIS_MAXMEMORY` | `256mb` | Compose-only Redis `maxmemory` cap (`allkeys-lru`). |
| `LOG_LEVEL` | `INFO` | Root log level. |

## Appendix B: Glossary

- **Short code**: the 6-character Base62 identifier stored in `urls.short_code`.
- **Short URL**: `{PUBLIC_BASE_URL}/{short_code}`.
- **Cache-aside**: the application reads the cache first, then the database on a
  miss, and fills the cache.
- **Collision**: two generated codes are identical; the unique index rejects the
  second insert and the service retries.
- **TTL**: time to live; here, the remaining seconds until `expires_at`.
- **p99**: 99th percentile latency; 1% of requests are slower.
- **RPS / RPM**: requests per second / per minute.

## Appendix C: Calculation notes

```text
Literal brief:
  reads   = 300/min = 5/s
  writes  = 300 / 50 = 6/min = 0.1/s
  writes/day = 6 * 60 * 24 = 8,640
  writes/30d = 259,200
  reads/day  = 300 * 60 * 24 = 432,000
  reads/30d  = 12,960,000

Implied by the brief's 518,400/day:
  518,400 writes/day / 86,400 s = 6 writes/s
  6 * 50 = 300 reads/s
  518,400 * 50 = 25,920,000 reads/day
  25,920,000 * 30 = 777,600,000 reads/30d
  518,400 * 30 = 15,552,000 writes/30d

Code space:
  62^6 = 56,800,235,584
  occupancy at 15.5M = 15,500,000 / 56,800,235,584 = 0.000273
  new-code collision chance ≈ 0.0273% (1 in 3,665)
```
