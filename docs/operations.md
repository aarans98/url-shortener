# Operations Runbook

This runbook covers the local Docker Compose stack and the production concerns
that matter for the URL shortener. Design rationale lives in
[system-design.md](./system-design.md).

## 1. Local stack

### Start

```bash
cd url-shortener
cp .env.example .env
docker compose up --build
```

### URLs

| Service | URL |
| --- | --- |
| UI | <http://localhost:3000> |
| API | <http://localhost:8080> |
| Health | <http://localhost:8080/health> |
| PostgreSQL | `localhost:5432` (`urlshortener` / `urlshortener`) |
| Redis | `localhost:6379` |

Default Basic credentials: `admin` / `admin`.

Compose also reads `URL_TTL_DAYS`, `CLEANUP_INTERVAL_MINUTES`,
`CLEANUP_BATCH_SIZE`, and `REDIS_MAXMEMORY` from `.env`. The local defaults are
30 days, hourly cleanup, and a 256 MB Redis cap. The Codespaces demo overrides
these with 3 days and 15-minute cleanup; see §12.

### Stop

```bash
docker compose down
```

Remove the database volume as well:

```bash
docker compose down -v
```

### Logs

```bash
docker compose logs -f api
docker compose logs -f web
docker compose logs -f postgres redis
```

### Rebuild one service

```bash
docker compose build api
docker compose up -d api
```

## 2. Health and readiness

```bash
curl -s http://localhost:8080/health | jq
```

| Status | HTTP | Meaning | Action |
| --- | ---: | --- | --- |
| `UP` | 200 | DB and Redis reachable. | None. |
| `DEGRADED` | 200 | DB up, Redis down. Redirects fall back to PostgreSQL. | Check Redis; expect higher latency and DB load. |
| `DOWN` | 503 | DB down. Generate and cache misses fail. | Restore PostgreSQL. |

The Compose healthcheck considers only HTTP status. A `DEGRADED` API is still
healthy from the container's perspective because it can serve redirects.

## 3. Common checks

### Database

```bash
docker compose exec postgres psql -U urlshortener -d urlshortener
```

Useful queries:

```sql
-- total rows and retention window
SELECT count(*) AS rows,
       min(created_at) AS oldest,
       max(created_at) AS newest
FROM urls;

-- active vs expired
SELECT count(*) FILTER (WHERE expires_at > NOW()) AS active,
       count(*) FILTER (WHERE expires_at <= NOW()) AS expired
FROM urls;

-- size
SELECT pg_size_pretty(pg_total_relation_size('urls')) AS total_size;

-- indexes
SELECT indexname, pg_size_pretty(pg_relation_size(indexname::regclass)) AS size
FROM pg_indexes
WHERE tablename = 'urls'
ORDER BY indexname;
```

### Redis

```bash
docker compose exec redis redis-cli ping
docker compose exec redis redis-cli info memory
docker compose exec redis redis-cli config get maxmemory
docker compose exec redis redis-cli config get maxmemory-policy
docker compose exec redis redis-cli --scan --pattern 'url:*' | head
docker compose exec redis redis-cli ttl url:aB12Z9
```

`maxmemory-policy` should be `allkeys-lru`, and `maxmemory` should match
`REDIS_MAXMEMORY` (`256mb` by default).

Expected value: a positive TTL no greater than the time remaining until the
database `expires_at`.

### API

```bash
# 401 envelope
curl -i -H 'Content-Type: application/json' \
  -d '{"url":"https://example.com"}' \
  http://localhost:8080/v1/generate

# 200 + short URL
curl -s -u admin:admin -H 'Content-Type: application/json' \
  -d '{"url":"https://example.com"}' \
  http://localhost:8080/v1/generate | jq

# 302
curl -i http://localhost:8080/<code>
```

## 4. Failure runbook

| Symptom | Likely cause | Check | Action |
| --- | --- | --- | --- |
| `401` on generate | Wrong Basic credentials | Compare `.env` with UI credentials panel | Update credentials or `.env`; rebuild web if defaults changed. |
| `Could not reach the API` in UI | API not running / wrong URL | `curl localhost:8080/health` | Start API; check `PUBLIC_BASE_URL`. |
| CORS error in browser | UI origin not allowed | `docker compose logs api`; inspect `CORS_ALLOWED_ORIGIN` | Set to the exact UI origin and restart API. |
| `500` on generate | DB down, schema missing, collision exhaustion | API logs; `/health`; Flyway startup logs | Restore DB; inspect unique index; check collision metric. |
| Redirect returns `404` immediately | Code unknown or expired | Query `urls` by `short_code` | Check `expires_at`; check that the code was copied exactly. |
| Redirect points to wrong host | `PUBLIC_BASE_URL` wrong | `docker compose config`; API startup log | Set `PUBLIC_BASE_URL` to the browser-reachable API URL and rebuild web. |
| API starts then exits | PostgreSQL not ready / Flyway failure | `docker compose logs api postgres` | Wait for `pg_isready`; inspect migration errors. |
| Slow redirects | Redis down/slow, cache miss storm | `/health`, Redis latency, DB pool | Restore Redis; check `REDIS_TIMEOUT_MS`; scale DB/API. |
| Disk growth | Cleanup disabled/failing | API logs; expired row count | Enable cleanup; run manual cleanup; add storage. |
| Codespaces UI cannot reach API | Forwarded API port is private or stale URLs | **Ports** tab; `grep -E 'PUBLIC_BASE_URL\|CORS_ALLOWED_ORIGIN' .env` | Make ports `3000` and `8080` public, then re-run `.devcontainer/start.sh`. |
| Codespaces links point at `localhost` | `.env` was written outside Codespaces or is stale | `grep PUBLIC_BASE_URL .env` | Re-run `.devcontainer/start.sh` and rebuild `web`. |
| `port is already allocated` | Host port conflict | `ss -ltnp \| grep -E '3000\|5432\|6379\|8080'` | Stop the conflicting service or change ports in Compose. |

## 5. Maintenance tasks

### Run cleanup manually

The cleanup job runs hourly by default. To force the same SQL manually:

```sql
DELETE FROM urls
WHERE id IN (
    SELECT id
    FROM urls
    WHERE expires_at <= NOW()
    ORDER BY expires_at
    LIMIT 1000
);
```

Repeat until no rows are deleted. In production, prefer the scheduled worker so
deletes stay batched and observable.

### Change the default lifetime

Set `URL_TTL_DAYS` and restart the API. Existing rows keep their original
`expires_at`; only new links use the new value.

### Change credentials

1. Update `BASIC_AUTH_USERNAME` / `BASIC_AUTH_PASSWORD` in `.env`.
2. `docker compose up -d --build api web`.
3. Update the UI credentials panel or clear the saved session values.

The web image receives the default credentials at build time. Changing `.env`
without rebuilding the web image updates the API but not the UI defaults.

### Change the public base URL

`PUBLIC_BASE_URL` is used by the API to build `short_url` and by the web build as
`VITE_API_BASE_URL`.

```bash
# example: expose the API on a different host/port
PUBLIC_BASE_URL=http://192.168.1.20:8080 docker compose up -d --build
```

The browser must be able to reach that address.

## 6. Backups and recovery

Local Compose data lives in the `pgdata` volume.

Backup:

```bash
docker compose exec -T postgres \
  pg_dump -U urlshortener -d urlshortener -Fc > urlshortener.dump
```

Restore:

```bash
cat urlshortener.dump | docker compose exec -T postgres \
  pg_restore -U urlshortener -d urlshortener --clean --if-exists
```

For production:

- Use managed PostgreSQL with point-in-time recovery.
- Keep at least 7 days of backups; 30 days if policy requires it.
- Test a restore quarterly.
- Redis is a cache and does not need backups. A cold cache only increases DB
  load.
- Store credentials in a secret manager, not in the repository.

## 7. Scaling

The API is stateless. Scale it horizontally behind a load balancer:

```text
API replicas: 3+ for availability
Hikari pool per replica: 10 (adjust to DB connection budget)
PostgreSQL: vertical first, then read replica for redirects if needed
Redis: managed/cluster with replica; allkeys-lru
```

Watch these signals before scaling:

- API CPU and request queueing.
- PostgreSQL connection saturation and slow query rate.
- Redis latency, hit ratio, and evictions.
- p99 redirect latency.
- Cache-miss rate during incidents.

If Redis is unavailable, redirect traffic goes to PostgreSQL. At 300 reads/s this
is still an indexed point lookup, but p99 will rise. Restore Redis first rather
than scaling the database blindly.

## 8. Security checklist

- [ ] Change `admin` / `admin` before exposing the service.
- [ ] Never bake production credentials into a public UI bundle. The Codespaces
      demo does this for convenience and must stay disposable.
- [ ] Terminate TLS at the edge and redirect HTTP to HTTPS.
- [ ] Keep PostgreSQL and Redis on a private network.
- [ ] Do not publish database/Redis ports in production.
- [ ] Set a Redis `maxmemory` and `allkeys-lru` policy.
- [ ] Add rate limiting for `/v1/generate` and abusive redirect traffic.
- [ ] Add phishing/malware blocklists if the service is public.
- [ ] Avoid logging full destination URLs.
- [ ] Rotate Basic credentials; prefer OAuth2/API keys for real users.
- [ ] Restrict `CORS_ALLOWED_ORIGIN` to the production UI origin.
- [ ] Set request body size limits at the edge.
- [ ] Run dependency and container image scans.

## 9. Load test plan

Use k6 or a similar tool. Two profiles:

### Baseline (literal brief)

```text
reads:  5 req/s for 10 minutes
writes: 0.1 req/s for 10 minutes
```

Assertions:

- redirect p99 < 100 ms
- generate p99 < 250 ms
- 0 unexpected 5xx

### Growth profile (implied by 15 M/month)

```text
reads:  300 req/s for 10 minutes
writes: 6 req/s for 10 minutes
```

Then spike reads to 900 req/s for 2 minutes. Watch:

- cache hit ratio
- PostgreSQL pool saturation
- Redis latency
- p99 redirect latency
- error rate

### Failure drills

1. Stop Redis. Verify redirects still return `302`, health is `DEGRADED`, and the
   cache-miss rate rises as expected.
2. Stop PostgreSQL. Verify generate returns `500` and health returns `503`.
3. Restart PostgreSQL. Verify recovery without restarting the API.
4. Disable cleanup, insert expired rows, and verify reads still return `404`.
5. Force a short-code collision (temporarily mock the generator) and verify the
   retry path.

## 10. Useful commands

```bash
# validate compose file and resolved environment
docker compose config

# rebuild everything from scratch
docker compose build --no-cache

# follow API logs only
docker compose logs -f --tail=200 api

# open a shell in the API container
docker compose exec api sh

# check the API image size
docker images | grep url-shortener

# run backend tests locally
cd backend && mvn test

# build the UI locally
cd frontend && npm ci && npm run build

# end-to-end smoke test against a running API
bash scripts/smoke-test.sh http://localhost:8080
```

## 11. Production checklist

- [ ] API replicas ≥ 3 across zones.
- [ ] Managed PostgreSQL with HA and PITR.
- [ ] Redis with replica, auth, and memory policy.
- [ ] Flyway migration job gated before rollout.
- [ ] Single retention worker or advisory-lock-protected cleanup.
- [ ] Structured logs with request IDs.
- [ ] Metrics and p99 alerts.
- [ ] Distributed tracing.
- [ ] WAF/rate limits and URL blocklists.
- [ ] Secrets from a manager, not environment files in git.
- [ ] Backup restore tested.
- [ ] Runbook reviewed by on-call.

## 12. GitHub Codespaces demo

The repository ships a dev container for a one-click live demo. It is useful for
reviewers, not for production traffic.

### Start

1. Open the repository on GitHub.
2. Go to **Code → Codespaces → Create codespace on main** (or use the badge in
   the README).
3. Wait for the post-start task. It builds the images and starts all four
   services.

The dev container runs Docker-in-Docker and writes a gitignored `.env` with the
current forwarded URLs:

| Variable | Value |
| --- | --- |
| `PUBLIC_BASE_URL` | `https://<codespace>-8080.<domain>` |
| `CORS_ALLOWED_ORIGIN` | `https://<codespace>-3000.<domain>` |
| `BASIC_AUTH_USERNAME` | `demo` |
| `BASIC_AUTH_PASSWORD` | random on first start |
| `URL_TTL_DAYS` | `3` |
| `CLEANUP_INTERVAL_MINUTES` | `15` |
| `REDIS_MAXMEMORY` | `256mb` |

The post-start log prints the credentials; the UI also prefills them because they
are baked into the web build. The password is therefore public with the UI
bundle. It keeps casual visitors from writing links, but it is not a secret.

### URLs

| Service | URL |
| --- | --- |
| UI | `https://<codespace>-3000.<domain>` |
| API | `https://<codespace>-8080.<domain>` |
| Health | `https://<codespace>-8080.<domain>/health` |

Ports `3000` and `8080` are marked public in `.devcontainer/devcontainer.json`
so the browser can call the API cross-origin and the demo can be shared. If your
organization restricts public ports, change the visibility in the **Ports** tab.
Where allowed, the CLI equivalent is:

```bash
gh codespace ports visibility 3000:public 8080:public -c "$CODESPACE_NAME"
```

### Lifecycle and data

- Stop/resume keeps the containers and the `pgdata` Docker volume. Links survive.
- Data is not durable: deleting the codespace, and possibly rebuilding the dev
  container, starts with an empty database.
- Redis is deliberately ephemeral and refills from PostgreSQL.
- Links expire after 3 days; expired rows are cleaned every 15 minutes.
- The write endpoint has no rate limiting. Treat a widely shared demo as
  disposable and reset it frequently.

### Reset

```bash
bash .devcontainer/reset.sh
```

This runs `docker compose down -v` and then starts the stack again. The
credentials in `.env` are preserved. Delete `.env` first if you want a new random
password.

### Logs and commands

```bash
docker compose ps
docker compose logs -f api web
bash .devcontainer/start.sh   # re-run after a restart or config change
```

### CI

`.github/workflows/ci.yml` is separate from the Codespaces demo. It runs backend
tests, builds the UI, and boots the Compose stack on a GitHub-hosted runner for
an end-to-end smoke test:

- `GET /health` returns `200`.
- `POST /v1/generate` without auth returns `401`.
- Invalid URLs return `400`.
- A generated short URL returns `302` with the original `Location`.
- An unknown code returns `404`.

The workflow tears the stack down with `docker compose down -v`. It does not
publish a URL and does not keep state.

### Quota and cost

Codespaces is metered. Personal accounts include 120 core-hours (60 hours on a
2-core machine) and 15 GB-month of storage per month on GitHub Free, or 180
core-hours and 20 GB-month on Pro. Organization-owned repositories have no
included quota. Beyond the quota, compute is $0.18/hour on a 2-core machine and
storage is $0.07/GB-month; without a payment method, usage is blocked when the
quota runs out. See
[GitHub Codespaces billing](https://docs.github.com/en/billing/concepts/product-billing/github-codespaces).

Stop the codespace when you are done. The default idle timeout is 30 minutes,
but a shared demo can stay active and consume quota. The Docker-in-Docker dev
container uses a custom image and four containers, so it uses more storage and
compute than the static preview. Delete unused codespaces to reclaim storage.
