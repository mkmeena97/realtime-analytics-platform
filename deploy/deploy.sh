#!/usr/bin/env bash
# Builds and starts (or updates) the whole platform on the server.
#
#   bash deploy/deploy.sh          # get the latest code from GitHub, rebuild what changed, restart it
#   bash deploy/deploy.sh --no-pull
set -euo pipefail
cd "$(dirname "$0")/.."

[ -f .env ] || { echo "No .env yet. Run: bash deploy/make-env.sh you@example.com" >&2; exit 1; }

if [ "${1:-}" != "--no-pull" ]; then
  git pull --ff-only
fi

COMPOSE=(docker compose -f docker-compose.yml -f deploy/docker-compose.prod.yml --profile app)
"${COMPOSE[@]}" build
"${COMPOSE[@]}" up -d --remove-orphans
docker image prune -f >/dev/null

HOST=$(grep '^PUBLIC_HOST=' .env | cut -d= -f2)
echo
echo "Starting. The first start takes a few minutes (Keycloak, then the services)."
echo "Watch it with:  ${COMPOSE[*]} ps"
echo "Then open:      https://$HOST"
