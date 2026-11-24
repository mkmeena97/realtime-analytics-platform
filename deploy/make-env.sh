#!/usr/bin/env bash
# Writes the server's .env with strong random passwords and the public address.
#
#   bash deploy/make-env.sh admin@example.com            # address from the server's public IP (sslip.io)
#   bash deploy/make-env.sh admin@example.com analytics.example.com   # your own domain
#
# Without a domain the address is <ip-with-dashes>.sslip.io, a free name that points at the IP,
# so HTTPS and login work. Never overwrites an existing .env: its keys must stay the same.
set -euo pipefail
cd "$(dirname "$0")/.."

ADMIN_EMAIL="${1:?Give the email of the first Admin, e.g. bash deploy/make-env.sh you@example.com}"
HOST="${2:-}"

if [ -f .env ]; then
  echo ".env already exists. Edit it by hand instead (changing the secrets breaks stored data)." >&2
  exit 1
fi

if [ -z "$HOST" ]; then
  IP=$(curl -fsS https://api.ipify.org || curl -fsS https://ifconfig.me)
  HOST="${IP//./-}.sslip.io"
fi

secret() { openssl rand -hex 24; }
ADMIN_PASSWORD="Temp$(openssl rand -hex 6)"

umask 077
cat > .env <<ENV
# Server settings written by deploy/make-env.sh on $(date -u +%Y-%m-%d). Keep this file private.
PUBLIC_HOST=$HOST

POSTGRES_SUPERUSER=postgres
POSTGRES_SUPERUSER_PASSWORD=$(secret)
POSTGRES_HOST=postgres
POSTGRES_PORT=5440
KEYCLOAK_DB_PASSWORD=$(secret)
DATASOURCE_DB_PASSWORD=$(secret)
DASHBOARD_DB_PASSWORD=$(secret)
ALERTS_DB_PASSWORD=$(secret)

REDIS_HOST=redis
REDIS_PORT=6379
REDIS_PASSWORD=$(secret)

KAFKA_PORT=6003
KAFKA_BOOTSTRAP_SERVERS=kafka:19092

KEYCLOAK_ADMIN_USERNAME=kcadmin
KEYCLOAK_ADMIN_PASSWORD=$(secret)
KEYCLOAK_GATEWAY_CLIENT_SECRET=$(secret)
KEYCLOAK_SERVICE_CLIENT_SECRET=$(secret)
KEYCLOAK_PUBLIC_URL=https://$HOST
KEYCLOAK_INTERNAL_URL=http://keycloak:8180
KEYCLOAK_REALM=analytics

ANALYTICS_ADMIN_EMAIL=$ADMIN_EMAIL
ANALYTICS_ADMIN_PASSWORD=$ADMIN_PASSWORD
ANALYTICS_ADMIN_FIRST_NAME=Admin
ANALYTICS_ADMIN_LAST_NAME=User

SESSION_COOKIE_SECURE=true
APP_ALLOWED_ORIGINS=https://$HOST

DATASOURCE_SECRET_KEY=$(openssl rand -base64 32)
API_SOURCES_ALLOW_PRIVATE_NETWORKS=false

# Email. Until you set a real SMTP server, emails go to Mailpit on the server (see deploy/README.md).
# Example with Gmail (needs an app password): SMTP_HOST_IN_DOCKER=smtp.gmail.com, SMTP_PORT=587,
# SMTP_AUTH=true, SMTP_STARTTLS=true, SMTP_USERNAME=you@gmail.com, SMTP_PASSWORD=<app password>
SMTP_HOST_IN_DOCKER=mailpit
SMTP_HOST=mailpit
SMTP_PORT=1025
MAIL_FROM=Analytics <alerts@$HOST>
APP_PUBLIC_URL=https://$HOST

GRAFANA_ADMIN_PASSWORD=$(secret)
ENV

echo "Wrote .env for https://$HOST"
echo
echo "First Admin login:  $ADMIN_EMAIL"
echo "Temporary password: $ADMIN_PASSWORD   (you choose a new one at first login)"
echo
echo "Next: bash deploy/deploy.sh"
