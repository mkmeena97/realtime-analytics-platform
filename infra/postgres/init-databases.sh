#!/bin/bash
# Runs once, when the PostgreSQL volume is first created.
# Creates one database and one login per component, so no service can read another's tables.
set -euo pipefail

create_db() {
  local db="$1" user="$2" password="$3"
  echo "Creating database '$db' owned by '$user'"
  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres \
       -v db="$db" -v user="$user" -v password="$password" <<-'EOSQL'
	CREATE ROLE :"user" LOGIN PASSWORD :'password';
	CREATE DATABASE :"db" OWNER :"user";
	REVOKE ALL ON DATABASE :"db" FROM PUBLIC;
EOSQL
}

create_db keycloak   keycloak       "${KEYCLOAK_DB_PASSWORD:?KEYCLOAK_DB_PASSWORD is required}"
create_db datasource datasource_svc "${DATASOURCE_DB_PASSWORD:?DATASOURCE_DB_PASSWORD is required}"
# Add one line here for each new service, for example:
# create_db dashboard dashboard_svc "${DASHBOARD_DB_PASSWORD:?DASHBOARD_DB_PASSWORD is required}"
