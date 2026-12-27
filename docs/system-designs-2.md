# RFC-0002: Business Analytics Pipeline

| Field | Value |
| --- | --- |
| Design | RFC-0002 |
| Title | Business Analytics Pipeline |
| Status | Proposed. Not implemented. Open items are in [§13](#13-open-decisions). |
| Author | Ananda Aransa with Claude Code |
| Created | 2026-12-27 |
| Related | [RFC-0001 URL Shortener](./system-design.md), [API contract](./api.md), [Operations runbook](./operations.md) |

## 1. Summary

The service records one event per link creation, redirect, and not-found hit. A worker stores each event as a raw row. A daily job builds the dashboard tables from those rows.

- Link creation and redirects never wait for analytics.
- Each event has an `event_id`. Retries reuse it, so duplicates are dropped by the database.
- The raw table is the source of truth. The aggregates can be rebuilt at any time.
- Analytics runs on its own Postgres instance. Nothing on the redirect path touches it.

## 2. Goals and non-goals

**Goals**

- Show clicks, unique visitors, and links created per day.
- Break clicks down by device type, OS, and browser.
- Let an owner see only their own links.
- Report pipeline health: drops, lag, failed events.

**Non-goals (this phase)**

- Bot detection. Counts include bots. Dashboards label them "raw hits".
- Country and referrer breakdowns.
- Export of raw data before deletion.
- Real-time dashboards. Data is daily.

## 3. Decisions

| Topic | Decision |
| --- | --- |
| Link key | `short_code`. It is never reissued, including after cleanup. |
| Code reuse | Cleanup never frees a code for reuse. Custom codes follow the same rule. Enforcement is out of scope here. |
| Transport | Kafka in KRaft mode. Topic `url-events`, key = `event_id`, 12 partitions in prod, replication factor 3, `min.insync.replicas=2`. |
| Failure policy | Fire and forget for link creation and redirects. Count drops. Never block the request. |
| Analytics DB | Separate Postgres instance. No shared pool with the main DB. |
| Raw retention | 3 months. Drop old partitions. No export. |
| Aggregates | One daily scheduled job. |
| Device data | `device_type`, `os_type`, `browser`, parsed from the user agent at redirect. |
| Dropped fields | `link_id`, `country_code`, `referrer_host`. |

## 4. Architecture

```mermaid
flowchart LR
    V["Visitor"] -->|"GET /{code}"| S["url-shortener service"]
    UI["url-shortener web UI"] -->|"create link"| S
    DASH["analytics dashboard"] -->|"GET /v1/analytics/*"| S

    S -->|"302 redirect"| V
    S -->|"offer event (create or redirect), never blocks"| BQ["Bounded in-memory queue"]
    BQ -->|"async produce, acks=all"| K[["Kafka cluster, KRaft<br/>3 brokers in prod<br/>topic url-events, key = event_id"]]
    K --> W["Analytics worker"]
    W -->|"insert raw rows"| AN[("Analytics DB<br/>separate instance")]
    W -.->|"retries exhausted"| D[["Topic url-events.dlq"]]

    J["Daily precompute job<br/>in worker, 00:30 UTC"] -->|"build D-1 and D-2"| AN
    S -->|"read aggregates"| AN
    S -->|"create and read links"| M[("Main DB")]
```

| Component | Job |
| --- | --- |
| Redirect handler | Resolve the code, return 302, offer `link_redirected`. |
| Create handler | Save the link, return the response, offer `link_created`. |
| Bounded queue | Hold events for a short time. Drop the newest when full. |
| Kafka | Store events. Keep 7 days. |
| Analytics worker | Validate, insert raw rows, route failures to the DLQ. |
| Daily job | Build aggregates from raw rows. Runs in the worker. |
| Analytics DB | Raw rows and aggregates. |

### 4.1 Kafka layout

| Setting | Local (compose) | Prod |
| --- | --- | --- |
| Mode | KRaft, combined broker and controller | KRaft, 3 brokers, 3 controllers |
| Topic `url-events` partitions | 3 | 12 |
| Topic `url-events` replication factor | 1 | 3 |
| `min.insync.replicas` | 1 | 2 |
| `url-events` retention | 7 days | 7 days |
| Topic `url-events.dlq` | 3 partitions, 30 days | 3 partitions, 30 days |
| Producer | `acks=all`, idempotent | Same |

- 12 partitions allow up to 12 consumers in one group. Phase 1 needs far fewer.
- Local replication factor 1 tests the code path, not durability.
- Durability starts at the broker. Events still in the in-memory queue are lost on a crash.

## 5. Event contract

Three event types: `link_created`, `link_redirected`, and `link_not_found`.

`link_created`:

```json
{
  "schema_version": 1,
  "event_id": "0190f3a2-8d2e-7e5c-8b3f-6f9d2c1e5b78",
  "event_type": "link_created",
  "occurred_at": "2026-12-27T10:14:02.441Z",
  "short_code": "aB3xY",
  "owner": "alice",
  "destination_host": "example.com"
}
```

`link_created` has no device, browser, or visitor fields.

```json
{
  "schema_version": 1,
  "event_id": "0190f3a2-7c1e-7d4b-9a2f-5e8c1b0d4a67",
  "event_type": "link_redirected",
  "occurred_at": "2026-12-27T10:15:30.123Z",
  "short_code": "aB3xY",
  "status_code": 302,
  "destination_host": "example.com",
  "device_type": "mobile",
  "os_type": "android",
  "browser": "chrome",
  "visitor_hash": "<64 hex chars>"
}
```

| Field | Rule |
| --- | --- |
| `event_id` | UUIDv7. Created once, at redirect. Retries reuse it. |
| `occurred_at` | Server time, UTC, set at redirect. |
| `destination_host` | Host only. No path, no query string. |
| `device_type` | `desktop`, `mobile`, `tablet`, `unknown`. |
| `os_type` | `windows`, `macos`, `linux`, `android`, `ios`, `other`, `unknown`. |
| `visitor_hash` | HMAC of visitor data with a secret key. Salt rotates daily. |
| `owner` | Creator's Basic-auth user name. Present only on `link_created`. |

Never store the raw IP, the raw user agent, or the query string.

Payload stays under 1 KB.

## 6. Data model

**Analytics DB**

| Table | Key | Content |
| --- | --- | --- |
| `analytics_events` | PK `(event_date, event_id)`, partitioned by `event_date` | One row per event. Raw. |
| `analytics_links` | PK `short_code` | Owner and creation time. Filled from `link_created` events. |
| `daily_link_stats` | PK `(stat_date, short_code)` | Clicks and unique visitors per link per day. |
| `daily_dim_stats` | PK `(stat_date, short_code, dim, value)` | Clicks by `device_type`, `os_type`, `browser`. |
| `daily_business_stats` | PK `stat_date` | Totals: redirects, not-found hits, links created. |

**Main DB**

The main DB has no changes in this design. `urls` stays as it is.

### 6.1 ERD: analytics DB

Links join to events and stats on `short_code`. There are no foreign keys: the link and event tables sit in different databases, and events can outlive a link row.

```mermaid
erDiagram
    analytics_links ||--o{ analytics_events : "short_code (logical)"
    analytics_links ||--o{ daily_link_stats : "short_code"
    analytics_links ||--o{ daily_dim_stats : "short_code"

    analytics_links {
        text short_code PK
        text owner
        text destination_host
        timestamptz created_at
    }

    analytics_events {
        date event_date PK
        uuid event_id PK
        timestamptz occurred_at
        timestamptz ingested_at
        smallint schema_version
        text event_type
        text short_code
        smallint status_code
        text destination_host
        text device_type
        text os_type
        text browser
        text visitor_hash
    }

    daily_link_stats {
        date stat_date PK
        text short_code PK
        bigint clicks
        bigint unique_visitors
    }

    daily_dim_stats {
        date stat_date PK
        text short_code PK
        text dim PK
        text value PK
        bigint clicks
    }

    daily_business_stats {
        date stat_date PK
        bigint redirects
        bigint not_found_hits
        bigint links_created
    }
```

### 6.2 Partitions

- One partition per UTC day.
- Maintenance creates partitions 7 days ahead.
- An alert fires if the DEFAULT partition has rows.

Unique visitors do not add up across days. A 30-day unique count recomputes from raw rows or uses a HyperLogLog sketch. Daily uniques are stored; period uniques are not summed.

## 7. Redirect event sequence

```mermaid
sequenceDiagram
    autonumber
    actor V as Visitor
    participant H as Redirect handler
    participant Q as Bounded queue
    participant P as Kafka producer
    participant K as Kafka url-events
    participant W as Analytics worker
    participant DB as Analytics DB

    V->>H: GET /{code}
    H->>H: Resolve code, build event with event_id
    H-->>V: 302 Location
    H->>Q: offer(event)
    alt queue has room
        Q-->>H: accepted
    else queue full
        Q-->>H: rejected
        H->>H: increment analytics_events_dropped_total
    end
    Q->>P: take event
    P->>K: produce, acks=all, idempotent
    K->>W: deliver event
    W->>W: validate
    W->>DB: INSERT batch ON CONFLICT (event_date, event_id) DO NOTHING
    DB-->>W: committed
    W->>K: commit offset
```

Notes:

- Steps after `302` run off the request path.
- The redirect never waits for Kafka or the database.
- Link creation follows the same path, with `link_created` as the event type.
- If the worker crashes after the DB commit and before the offset commit, the batch is redelivered. The primary key drops the duplicates.

## 8. Daily precompute job

```mermaid
sequenceDiagram
    autonumber
    participant T as Scheduler 00:30 UTC
    participant L as Postgres advisory lock
    participant J as Derive job
    participant DB as Analytics DB

    T->>L: try lock "derive"
    alt lock held elsewhere
        L-->>T: skip, another instance runs it
    else lock acquired
        L-->>J: run for D-2, D-1
        loop each date
            J->>DB: BEGIN
            J->>DB: DELETE aggregates for date
            J->>DB: INSERT aggregates from raw partition
            J->>DB: COMMIT
        end
        J->>J: set derive_last_success metric
        J->>L: release lock
    end
```

Rules:

- Runs once per day, after UTC midnight.
- Rebuilds D-1 and D-2. The D-2 run picks up late events.
- Each date is delete-and-insert in one transaction. Reruns give the same result.
- Only one instance runs it at a time. The advisory lock enforces this.
- A date with no events writes zero rows.

## 9. Failure handling

| Failure | Behavior |
| --- | --- |
| Queue full | Drop the newest event. Increment `analytics_events_dropped_total{reason="queue_full"}`. |
| Kafka unavailable | Producer retries, then drops. Count in `analytics_publish_errors_total`. |
| Process shutdown | Flush for up to 5 seconds. Count what remains as `reason="shutdown"`. |
| Worker crash | Replay from last committed offset. Primary key removes duplicates. |
| Analytics DB down | Worker retries with backoff, then routes the batch to the DLQ. |
| Invalid event | Route to the DLQ at once. No retry. |
| `link_created` dropped | Link works. Its `analytics_links` row is missing, so the owner's view omits it. Count in `analytics_events_dropped_total`. |
| Derive job fails | Retry next run. Alert if `derive_last_success` is older than 26 hours. |
| Late event after D-2 | Lost from the dashboard. Visible only in raw rows. |

## 10. Metrics

Emit only through `InstrumentationService`. No `short_code` label.

| Metric | Type | Labels |
| --- | --- | --- |
| `analytics_events_offered_total` | counter | |
| `analytics_events_dropped_total` | counter | `reason` |
| `analytics_queue_depth` | gauge | |
| `analytics_publish_errors_total` | counter | `error_class` |
| `analytics_publish_seconds` | histogram | |
| `analytics_worker_inserted_total` | counter | |
| `analytics_worker_conflicts_total` | counter | |
| `analytics_dlq_total` | counter | `reason` |
| `analytics_derive_last_success_timestamp` | gauge | |
| `analytics_derive_failures_total` | counter | |

## 11. Dashboard and filters

**Filters**

- Date range, UTC day buckets. Presets: 7, 30, 90 days.
- Link (short code), search and multi-select.
- Device type, OS type, browser.
- Event type: redirected or not found.
- Scope: own links only. Admins can see all.

**Panels**

- KPIs: clicks, unique visitors, links created, active links, not-found hits.
- Trend: clicks and uniques per day, with links created as an overlay.
- Top links table: code, clicks, uniques, last clicked.
- Breakdowns: device type, OS, browser.
- Hour-by-weekday heatmap. Reads raw rows, so the range is capped.
- Footer: data completeness (dropped events as a share of offered events) and last derive date.

**Grafana (ops)**

- Redirect p99, queue depth, drops per second.
- Worker insert rate, conflicts, DLQ by reason.
- Derive freshness and failures.
- DEFAULT partition rows, disk use.

## 12. Configuration

| Variable | Default | Purpose |
| --- | --- | --- |
| `ANALYTICS_ENABLED` | `false` | Turns the pipeline on. |
| `ANALYTICS_QUEUE_CAPACITY` | `10000` | Bounded queue size. |
| `ANALYTICS_KAFKA_BOOTSTRAP` | none | Comma-separated broker list. Local: `localhost:9092`. Prod: three brokers, for example `kafka-1.example.com:9092,kafka-2.example.com:9092,kafka-3.example.com:9092`. |
| `ANALYTICS_KAFKA_TOPIC` | `url-events` | Event topic. |
| `ANALYTICS_KAFKA_DLQ_TOPIC` | `url-events.dlq` | Dead-letter topic. |
| `ANALYTICS_KAFKA_ACKS` | `all` | Producer acknowledgement level. Keep `all`. |
| `ANALYTICS_KAFKA_SECURITY_PROTOCOL` | `PLAINTEXT` | Local: `PLAINTEXT`. Prod managed service: `SASL_SSL`. |
| `ANALYTICS_KAFKA_SASL_USERNAME` | none | Required when protocol is `SASL_SSL`. Read from the secret store. |
| `ANALYTICS_KAFKA_SASL_PASSWORD` | none | Required when protocol is `SASL_SSL`. Read from the secret store. Never in `.env.example`. |
| `ANALYTICS_DB_URL` | none | Analytics DB connection. |
| `ANALYTICS_DERIVE_AT_UTC` | `00:30` | Daily job time. |
| `ANALYTICS_DERIVE_LOOKBACK_DAYS` | `2` | Dates rebuilt each run. |
| `ANALYTICS_RAW_RETENTION_DAYS` | `90` | Partitions older than this are dropped. |

Invalid values fail at startup, as in the rest of `AppConfig`. Secrets come from the environment, never from code.

## 13. Alternatives

Chosen: **A**. Other options are kept for comparison.

**A. Kafka, worker, raw table, daily job (chosen)**

- Pro: decoupled, replayable, ready for a second consumer.
- Con: Kafka to operate. Dashboard data is one day old.

**B. In-process batch writer**

- Redirect offers to a bounded queue. A background thread writes batches to the analytics DB.
- Pro: one fewer system. Fastest to ship.
- Con: a crash loses the buffer. A DB outage drops events. No replay.

**C. Redis Streams**

- Redirect adds to a stream. A consumer group reads and retries. A second stream is the DLQ.
- Pro: Redis already runs. Retry is built in.
- Con: needs its own Redis instance with `noeviction` and AOF. Failover can lose recent writes. Replay is weaker than Kafka.

## 14. Open decisions

| # | Question | Recommendation |
| --- | --- | --- |
| 1 | Where does the taken-code record live, and what shape? | Out of scope for this design. Reuse enforcement is deferred. |
| 2 | Owner and creation data reach the analytics DB how? | Decided: fire-and-forget `link_created` event. Known gap: a dropped event leaves the link without an owner row. Revisit with a transactional outbox if owner views must be complete. |
| 3 | Split expired links from missing links? | Add later if needed. |
| 4 | Track QR scans separately? | Not needed for now. |
| 5 | Transport: A or B? | Closed. A chosen (§13). |
| 6 | Prod Kafka: managed service or self-hosted? | Closed for now. Local Compose only. Prod is deferred. |

## Appendix A: Analytics API endpoints

Planned. Not built. All endpoints are read-only and require Basic auth. Non-owners see only their own links.

### A.1 Endpoint list

| Method | Path | Returns |
| --- | --- | --- |
| GET | `/v1/analytics/overview` | Daily totals for the date range. |
| GET | `/v1/analytics/links` | Clicks and uniques per link. |
| GET | `/v1/analytics/breakdown` | Clicks per device, OS, or browser. |

### A.2 GET /v1/analytics/overview

Query parameters:

| Param | Type | Required | Rules |
| --- | --- | --- | --- |
| `from` | date (`YYYY-MM-DD`) | Yes | UTC. |
| `to` | date (`YYYY-MM-DD`) | Yes | UTC. Inclusive. `from` must not be after `to`. |

Response `200`:

```json
{
  "success": true,
  "data": {
    "from": "2026-12-01",
    "to": "2026-12-07",
    "redirects": 15230,
    "not_found_hits": 412,
    "links_created": 88,
    "unique_visitors": 9120,
    "daily": [
      { "date": "2026-12-01", "redirects": 2104, "not_found_hits": 61, "links_created": 12 }
    ]
  }
}
```

Source: `daily_business_stats` for totals, `daily_link_stats` for uniques.

### A.3 GET /v1/analytics/links

Query parameters:

| Param | Type | Required | Rules |
| --- | --- | --- | --- |
| `from`, `to` | date | Yes | As above. |
| `short_code` | string | No | Filter to one link. |
| `page` | integer | No | Default `1`. |
| `size` | integer | No | Default `20`. Max `100`. |

Response `200`:

```json
{
  "success": true,
  "data": {
    "page": 1,
    "size": 20,
    "total": 143,
    "items": [
      { "short_code": "aB3xY", "clicks": 530, "unique_visitors": 311, "last_clicked_at": "2026-12-07T09:41:00Z" }
    ]
  }
}
```

Source: `daily_link_stats`.

### A.4 GET /v1/analytics/breakdown

Query parameters:

| Param | Type | Required | Rules |
| --- | --- | --- | --- |
| `from`, `to` | date | Yes | As above. |
| `dim` | string | Yes | `device_type`, `os_type`, or `browser`. |
| `short_code` | string | No | Filter to one link. |

Response `200`:

```json
{
  "success": true,
  "data": {
    "dim": "device_type",
    "items": [
      { "value": "mobile", "clicks": 9120 },
      { "value": "desktop", "clicks": 5210 },
      { "value": "unknown", "clicks": 90 }
    ]
  }
}
```

Source: `daily_dim_stats`.

### A.5 Error codes

Existing envelope: `{"success":false,"errors":[{"code","entity","cause"}]}`.

| Code | HTTP | Entity | Cause |
| --- | ---: | --- | --- |
| `900400` | 400 | `date_range` | `from` missing, not a date, after `to`, or range over 90 days. |
| `900400` | 400 | `dim` | Missing or not one of the allowed values. |
| `900400` | 400 | `page`, `size` | Not an integer, or out of range. |
| `900401` | 401 | `auth` | Missing or wrong Basic credentials. |
| `900404` | 404 | `short_code` | Link not found, or owned by another user. Same response, so existence is not leaked. |
| `900500` | 500 | `internal` | Server error. |

`entity` values stay fixed and low-cardinality. Never echo user input.
