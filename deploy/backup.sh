#!/usr/bin/env bash
# Copies everything that cannot be rebuilt into backups/<date>: all PostgreSQL databases (users,
# dashboards, charts, alerts, reports, data source settings), the stored data files and .env.
# Copy the backups folder off the server regularly, e.g. with scp.
#
#   bash deploy/backup.sh
set -euo pipefail
cd "$(dirname "$0")/.."

DIR="backups/$(date -u +%Y-%m-%d-%H%M)"
mkdir -p "$DIR"
umask 077
COMPOSE=(docker compose -f docker-compose.yml -f deploy/docker-compose.prod.yml)
SUPERUSER=$(grep '^POSTGRES_SUPERUSER=' .env | cut -d= -f2)

"${COMPOSE[@]}" exec -T postgres pg_dumpall -U "$SUPERUSER" | gzip > "$DIR/postgres.sql.gz"
docker run --rm -v analytics-platform_datasource-storage:/data:ro -v "$PWD/$DIR":/backup alpine \
  tar czf /backup/storage.tar.gz -C /data .
cp .env "$DIR/env"
echo "Backup written to $DIR"
ls -lh "$DIR"
