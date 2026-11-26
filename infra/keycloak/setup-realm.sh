#!/bin/bash
# Brings an existing Keycloak realm up to date with what the platform needs. The realm file
# (analytics-realm.json) is only imported on the very first start, so settings added later are
# applied here. Runs on every `docker compose up` (keycloak-setup container) and is safe to repeat.
#
# Ensures:
#   - realm role SERVICE (for service-to-service calls only; never give it to a person),
#   - confidential client "analytics-services" with a service account, its secret from .env,
#     the analytics-api audience and the roles claim,
#   - that service account has SERVICE and may look up users (realm-management: view-users).
set -euo pipefail

export HOME=/tmp
KC=/opt/keycloak/bin/kcadm.sh
REALM="${KEYCLOAK_REALM:-analytics}"
CLIENT=analytics-services

if ! $KC config credentials --server http://keycloak:8180 --realm master \
      --user "$KEYCLOAK_ADMIN_USERNAME" --password "$KEYCLOAK_ADMIN_PASSWORD" >/dev/null; then
  echo "Could not sign in to Keycloak as $KEYCLOAK_ADMIN_USERNAME. Check KEYCLOAK_ADMIN_USERNAME and KEYCLOAK_ADMIN_PASSWORD in .env."
  exit 1
fi

if ! $KC get "roles/SERVICE" -r "$REALM" >/dev/null 2>&1; then
  echo "Creating role SERVICE"
  $KC create roles -r "$REALM" -s name=SERVICE -s "description=Internal service-to-service calls. Never assign to a person." >/dev/null
fi

ID=$($KC get clients -r "$REALM" -q clientId=$CLIENT --fields id --format csv --noquotes)
if [ -z "$ID" ]; then
  echo "Creating client $CLIENT"
  $KC create clients -r "$REALM" -f - >/dev/null <<JSON
{
  "clientId": "$CLIENT",
  "name": "Analytics internal services",
  "description": "Service-to-service calls (client credentials). No user can sign in with it.",
  "enabled": true,
  "protocol": "openid-connect",
  "publicClient": false,
  "clientAuthenticatorType": "client-secret",
  "standardFlowEnabled": false,
  "implicitFlowEnabled": false,
  "directAccessGrantsEnabled": false,
  "serviceAccountsEnabled": true,
  "protocolMappers": [
    {"name": "analytics-api-audience", "protocol": "openid-connect", "protocolMapper": "oidc-audience-mapper",
     "config": {"included.custom.audience": "analytics-api", "access.token.claim": "true", "id.token.claim": "false"}},
    {"name": "realm-roles", "protocol": "openid-connect", "protocolMapper": "oidc-usermodel-realm-role-mapper",
     "config": {"claim.name": "roles", "multivalued": "true", "jsonType.label": "String", "access.token.claim": "true"}}
  ]
}
JSON
  ID=$($KC get clients -r "$REALM" -q clientId=$CLIENT --fields id --format csv --noquotes)
fi

# Keep the secret in step with .env.
$KC update "clients/$ID" -r "$REALM" -s "secret=$KEYCLOAK_SERVICE_CLIENT_SECRET"

$KC add-roles -r "$REALM" --uusername "service-account-$CLIENT" --rolename SERVICE
$KC add-roles -r "$REALM" --uusername "service-account-$CLIENT" --cclientid realm-management --rolename view-users

# Where logins and logouts may return: the local addresses, plus the public https address when the
# platform is published (a server, or a Cloudflare Tunnel from this computer).
PUBLIC_URL="${APP_PUBLIC_URL:-}"
PUBLIC_URL="${PUBLIC_URL%/}"
REDIRECTS='"http://localhost:5173/login/oauth2/code/keycloak","http://localhost:3000/login/oauth2/code/keycloak"'
ORIGINS='"+"'
LOGOUTS="http://localhost:5173/##http://localhost:3000/"
if [[ "$PUBLIC_URL" == https://* ]]; then
  REDIRECTS="$REDIRECTS,\"$PUBLIC_URL/login/oauth2/code/keycloak\""
  ORIGINS="$ORIGINS,\"$PUBLIC_URL\""
  LOGOUTS="$LOGOUTS##$PUBLIC_URL/"
fi
GATEWAY_ID=$($KC get clients -r "$REALM" -q clientId=analytics-gateway --fields id --format csv --noquotes)
$KC update "clients/$GATEWAY_ID" -r "$REALM" \
  -s "redirectUris=[$REDIRECTS]" \
  -s "webOrigins=[$ORIGINS]" \
  -s "attributes.\"post.logout.redirect.uris\"=$LOGOUTS"
echo "Logins may return to: $REDIRECTS"

echo "Keycloak realm $REALM is up to date"
