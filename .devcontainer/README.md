# Codespaces demo

This dev container starts the full URL Shortener stack (PostgreSQL, Redis, API,
and UI) inside a GitHub Codespace.

## What happens on start

1. `docker-in-docker` starts a Docker daemon inside the dev container.
2. `start.sh` computes the forwarded URLs for this codespace and writes them to
   the gitignored root `.env`.
3. It generates a random Basic auth password on first start, then runs
   `docker compose up -d --build`.
4. It waits for `/health` on both the API and the UI.

Demo defaults written to `.env`:

| Variable | Value |
| --- | --- |
| `PUBLIC_BASE_URL` | `https://<codespace>-8080.<domain>` |
| `CORS_ALLOWED_ORIGIN` | `https://<codespace>-3000.<domain>` |
| `URL_TTL_DAYS` | `3` |
| `CLEANUP_INTERVAL_MINUTES` | `15` |
| `REDIS_MAXMEMORY` | `256mb` |

The generated username and password are printed in the post-start log and are
prefilled in the UI credentials panel. The values survive stop/start because
`.env` and the Compose `pgdata` volume are kept. Data is not durable: deleting
the codespace, and possibly rebuilding the dev container, starts fresh.

## Commands

```bash
# follow the logs
docker compose logs -f api web

# wipe the demo database and restart
bash .devcontainer/reset.sh

# stop the stack without deleting data
docker compose down
```

## Sharing

Ports `3000` and `8080` are marked public in `devcontainer.json` so a shared
codespace URL can reach both the UI and the API. If your organization restricts
public ports, change the visibility in the **Ports** tab. Stop the codespace when
it is not in use.

This is a demo environment, not production hosting. The write endpoint is public
while the codespace is running, and the generated password is embedded in the
public UI bundle. Reset the demo after sharing it widely.
