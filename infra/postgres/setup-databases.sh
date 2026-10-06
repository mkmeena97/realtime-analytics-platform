#!/bin/bash
# Creates or updates one database and one login per component.
# Runs on every `docker compose up` (db-setup container) and is safe to repeat:
#   - missing logins and databases are created,
#   - passwords are reset to the values in .env, so editing .env never leaves a mismatch.
set -euo pipefail

ensure_db() {
  local db="$1" user="$2" password="$3"
  echo "Ensuring database '$db' with login '$user'"
  psql -v ON_ERROR_STOP=1 --dbname postgres -v db="$db" -v user="$user" -v password="$password" <<'EOSQL'
SELECT format('CREATE ROLE %I LOGIN', :'user')
 WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'user') \gexec
SELECT format('ALTER ROLE %I WITH LOGIN PASSWORD %L', :'user', :'password') \gexec
SELECT format('CREATE DATABASE %I OWNER %I', :'db', :'user')
 WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = :'db') \gexec
SELECT format('REVOKE ALL ON DATABASE %I FROM PUBLIC', :'db') \gexec
EOSQL
}

ensure_db keycloak   keycloak       "${KEYCLOAK_DB_PASSWORD:?KEYCLOAK_DB_PASSWORD is required}"
ensure_db datasource datasource_svc "${DATASOURCE_DB_PASSWORD:?DATASOURCE_DB_PASSWORD is required}"
ensure_db dashboard  dashboard_svc  "${DASHBOARD_DB_PASSWORD:?DASHBOARD_DB_PASSWORD is required}"
# Add one line here for each new service, for example:
# ensure_db alerts alert_svc "${ALERTS_DB_PASSWORD:?ALERTS_DB_PASSWORD is required}"

echo "Database setup complete"
