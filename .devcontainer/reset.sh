#!/usr/bin/env bash
#
# Wipes the Codespaces demo database and Redis cache, then starts a fresh stack.
# Credentials in .env are preserved. Delete .env first to generate a new password.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

compose() {
  if docker compose version >/dev/null 2>&1; then
    docker compose "$@"
  else
    docker-compose "$@"
  fi
}

printf '[codespaces] Removing the demo containers and volumes...\n'
compose down -v --remove-orphans

printf '[codespaces] Starting a fresh stack...\n'
bash "$ROOT/.devcontainer/start.sh"
