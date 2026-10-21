# Architecture

## Overview

```
Browser ──► Frontend (React, served by Vite in dev / Nginx in Docker)
              │  same origin: /api, /oauth2, /login/oauth2, /logout
              ▼
          API Gateway ──────────► Keycloak (login, users, roles, SSO, MFA)
          (Spring Cloud Gateway,     ▲
           backend-for-frontend)     │ public keys (JWKS)
              │  Bearer access token │
              ▼                      │
          Internal services ─────────┘   each verifies every token
          (datasource-service, ...)
              │            │
         PostgreSQL     Kafka  ◄── events between services
       (one DB each)    Redis  ◄── cache, gateway sessions, rate limits
```

## Components

| Component | Port (local) | Status | Responsibility |
|---|---|---|---|
| Keycloak | 8180 | Ready | Users, login, password policy, brute-force lockout, roles; later SSO, MFA, organizations |
| api-gateway | 8065 | Ready | Login flow, session cookie, CSRF, token relay, routing, rate limiting, `/api/me` |
| datasource-service | 8066 | Ready | File uploads, Parquet conversion, column detection, kept originals, API sources with scheduled refresh and change detection, webhooks |
| analytics-service | 8067 | Ready | Table queries and chart aggregations with DuckDB on Parquet; CSV and Excel downloads |
| dashboard-service | 8068 | Ready | Saved charts, dashboards, overview dashboards per data source, and sharing (own database); removes charts and overviews of deleted sources |
| alert-service | 5050 | Ready | Alerts (rules, history, in-app and email notifications), scheduled reports, dashboard PDF and Excel downloads |
| Mailpit | 1025 (SMTP), 8025 (inbox) | Local only | Catches every email sent locally |
| realtime-service | 8069 | Ready | WebSocket at `/api/live`: tells each user's open pages when their data changed |
| PostgreSQL | 5440 | Ready | One database and one login per service |
| Redis | 6379 | Ready | Gateway sessions and rate limits now; data cache from Phase 2 |
| Kafka | 6003 | Ready | Event bus between services |
| Grafana (otel-lgtm) | 3001 | Ready | Traces, metrics and logs from every service |

Services are added in the phase that first needs them. Service ports 8065–8069 are taken (gateway
8065, datasource 8066, analytics 8067, dashboard 8068, realtime 8069); the next services use 5050,
5051, ... (the alert service gets 5050). Each service's health endpoint runs on a separate management
port: the service port plus 1000 (9065 ... 9069, then 6050, 6051, ...).

## How an alert fires

1. A data source's data changes, and the data source service publishes `DataSourceReady` or
   `DataSourceRefreshed` on Kafka.
2. The alert service checks every enabled alert on that source. It asks the analytics service for the
   number at `/internal/sources/{id}/aggregate` with its own service login (role `SERVICE`), on behalf
   of the alert's owner.
3. Each check stores one point (the history behind the trend chart). The alert row is locked while it
   is checked, so two checks at once cannot both fire.
4. If the condition holds and the alert was not already firing, or the cool-down has passed, a fired
   alert is saved together with an `AlertTriggered` event in the outbox, in one transaction.
5. The outbox relay publishes it on `alert.events`; the realtime service sends it to the owner's open
   pages, which show a pop-up and raise the unread count.
6. If email was chosen, a scheduled sender picks up pending emails (`SKIP LOCKED`, so several instances
   can run) and retries failures after 1, 2, 4, 8 and 16 minutes before giving up.
7. When a source is deleted, its alerts and their history are deleted too.

## How a webhook delivery flows

1. Another system POSTs JSON to `/api/hooks/{sourceId}`. The gateway lets this path through without
   a session or CSRF token (it is not called by browsers), caps the size at 6 MB and rate-limits per
   webhook in Redis.
2. The data source service compares the `X-Webhook-Token` with the stored SHA-256 hash (constant
   time; the same 401 for an unknown source and a wrong token). For an API source it only moves
   the next refresh to now. For a webhook source it checks the records, stamps each with
   `received_at` and stores the delivery in `push_batches` in PostgreSQL, then answers 202.
3. Every 2 seconds `PushApplier` takes each source with waiting deliveries under a PostgreSQL
   advisory lock (one instance per source), merges them into the Parquet file with DuckDB
   (`UNION ALL BY NAME`, so new fields become columns; the newest 5 million rows are kept, or only
   the latest delivery in replace mode), and announces DataSourceReady or DataSourceRefreshed
   through the outbox. From there it is the usual path: live updates, alerts, overview dashboard.
   A burst of deliveries is merged in one go, so the file is rewritten once, not per delivery.

## How a scheduled report is sent

1. Every 30 seconds the alert service looks for reports that are due. Each one is leased in a short
   transaction (`FOR UPDATE SKIP LOCKED`, lease of 15 minutes), so with several instances a report
   is sent once, and an instance that stops mid-send hands it to another when the lease runs out.
2. It loads the dashboard from the dashboard service (`/internal/dashboards/{id}?owner=`) and each
   chart's data from the analytics service, as the owner, with its own service login.
3. Charts are drawn as PNG pictures (JFreeChart, the app's palette and rules); number cards and
   tables are written as HTML. With "attach a PDF", the same content is laid out on A4 (PDFBox).
4. Each recipient gets their own email with the pictures embedded. The send is recorded, and the
   next time is worked out in the report's time zone (daylight saving time included). A failed
   send is tried again after 5 and 10 minutes.

Dashboard downloads use the same steps. Someone a dashboard is shared with can download it: the
dashboard service confirms access (`/internal/dashboards/{id}/viewable?user=`) and says whose data
it shows.

## How drill-down works

A chart's settings can hold a drill-down path (up to three columns); a chart over time drills into
finer periods by itself. Clicking a group adds a filter for it (a date range for periods) and shows
the next level. For your own charts the app sends that request to the analytics service. On a
shared dashboard the app sends only the clicked values, and the dashboard service builds the
request from the chart's own path (`share/Drill.java`), so viewers can follow the path the owner
set up and cannot ask other questions of the owner's data.

## How a table query flows

1. The browser posts the page, sort, search and filters to `/api/analytics/sources/{id}/rows`.
2. The gateway relays it with the user's access token.
3. The analytics service asks the data source service for that source with the same token. Ownership
   is decided there, so another user's source is a 404 here too, and the column list comes back.
4. The request is turned into SQL: column names must be among the source's columns, and every value
   is a bound parameter. A sandboxed, short-lived DuckDB reads only the storage folder, with capped
   memory and threads, and the query is cancelled after 20 seconds.
5. The page of rows and the matching row count are returned.

Both services read the same storage folder: `~/.analytics-platform/storage` locally, a shared Docker
volume (read-only for analytics) in Docker, and object storage such as S3 in production.

## Security model

1. **Login.** The browser is sent to Keycloak by the gateway (authorization-code flow with PKCE).
   Keycloak enforces the password policy (12+ characters, history) and locks accounts after 5 failed attempts.
2. **Session.** The gateway keeps the access and refresh tokens in its Redis-backed session. The browser
   only gets `ANALYTICS_SESSION`, an httpOnly, SameSite=Lax cookie (Secure over HTTPS). Scripts in the page
   can never read a token, so an XSS bug cannot steal one.
3. **CSRF.** Because a cookie authenticates the browser, every POST/PUT/DELETE must echo the `XSRF-TOKEN`
   cookie in the `X-XSRF-TOKEN` header.
4. **Token relay.** For each API call, the gateway attaches the user's access token (5-minute lifetime,
   refreshed automatically; refresh tokens rotate and cannot be reused). The browser's cookies are stripped.
5. **Every service verifies every token**: signature (RS256, keys from Keycloak), issuer, expiry and
   audience `analytics-api`. Services never trust the network or the gateway alone.
6. **Authorization.** The `roles` claim becomes `ROLE_ADMIN`, `ROLE_ANALYST`, `ROLE_VIEWER`. Data is
   always filtered by the owner's Keycloak id; another user's record answers 404, the same as a missing one.
7. **Logout** ends the gateway session and the Keycloak SSO session, which revokes the refresh tokens.
8. **Rate limiting** at the gateway: 20 requests per second per user (burst 40), counted in Redis.
9. **API sources.** Credentials are encrypted with AES-256-GCM (key `DATASOURCE_SECRET_KEY`, each value bound
   to its data source) and never returned. Outgoing calls may only reach public addresses (no localhost,
   private, link-local or metadata addresses), checked again on every redirect; credentials are not sent
   to a different host after a redirect. Answers are capped in size and time, and error messages never
   include the API's response. In production, also restrict the data source service's outbound traffic
   at the network level, since a DNS answer can change between the check and the call.
10. **Service-to-service calls.** Some work is done for someone other than the signed-in user (drawing a
    shared dashboard, finding who else sees a source). Services then use their own Keycloak login:
    client `analytics-services` (client credentials, secret `KEYCLOAK_SERVICE_CLIENT_SECRET`) with the
    realm role `SERVICE`, which is never given to a person. Only `SERVICE` tokens may call the
    `/internal/...` endpoints, which the gateway does not route. The service account may also look up
    users (Keycloak `view-users`), used when sharing by email. Shares are stored by Keycloak user id.
11. **Isolation.** Each service has its own database login and cannot read other services' tables.
   Health and metrics run on separate management ports that the gateway does not route.

## Events

Services publish facts on Kafka topics; other services react to them. Each event is written to an
`outbox_events` table in the same database transaction as the change it describes, and a relay sends
it to Kafka. If Kafka is down, events wait in the table and nothing is lost. Delivery is at least once,
so consumers ignore an `eventId` they have already handled.

| Topic | Key | Event types | Published by |
|---|---|---|---|
| `datasource.events` | data source id | `DataSourceReady` (first data, with columns and row count), `DataSourceRefreshed` (an API source's data changed; same fields), `DataSourceFailed` (an upload or first API fetch failed), `DataSourceRefreshFailed` (a later API refresh failed; last data kept), `DataSourceDeleted`, `DataSourceOriginalDiscarded` | datasource-service; consumed by dashboard-service and realtime-service |

Every event is a JSON envelope: `eventId`, `type`, `occurredAt`, `dataSourceId`, `ownerId`, `data`.

## How an API source refreshes

1. Every 5 seconds, each data source service instance claims the API sources that are due
   (`FOR UPDATE SKIP LOCKED`), at most as many as its refresh pool can take. Claimed sources get a
   5-minute lease, so a crashed instance's work is picked up again by another one.
2. The worker calls the API (sending `If-None-Match` with the last ETag), finds the records, and
   compares their SHA-256 fingerprint with the last one. Same data: nothing is stored or announced.
3. Changed data is converted to Parquet exactly like an uploaded JSON file and replaces the old file
   atomically, so the analytics service never reads a half-written file.
4. The outcome is saved with the next due time, and `DataSourceReady` or `DataSourceRefreshed` goes
   to Kafka through the outbox.

## How a shared dashboard is drawn

1. The recipient's page asks `/api/dashboards/shared/{id}`; the dashboard service checks the share
   (by the recipient's user id) and returns the layout and chart settings.
2. For each chart it posts to `/api/dashboards/shared/{id}/widgets/{widgetId}/data`. The dashboard
   service checks the share again, finds the chart through the dashboard (so only charts on it), and
   calls the analytics service's `/internal/sources/{id}/aggregate?owner=...` with its service token.
3. The analytics service checks the source with the data source service's `/internal/datasources/{id}?owner=...`
   (also service-only; the source must belong to that owner) and runs the chart's query.
4. Live updates: the realtime service asks the dashboard service (`/internal/sources/{id}/viewers`,
   cached 30 s) who else sees a changed source, and tells their open pages too.

## How live updates reach the browser

1. Each open page holds one WebSocket to `/api/live`. The gateway checks the session, refuses
   connections opened from other websites (Origin check), relays the user's access token, and forwards
   the connection to the realtime service, which validates the token like any other service.
2. Every realtime instance reads all `datasource.events` (its own consumer group) and sends a short
   message (type, data source id, time, row count) to the open connections of the source's owner only.
3. The page reloads the affected charts and tables through the normal API, so permissions and queries
   stay in one place and nothing sensitive travels over the WebSocket.
4. The realtime service closes a connection when its access token expires (code 4001). The page
   reconnects at once with a fresh token and reloads its data, so nothing is missed, and a disabled
   or signed-out user stops receiving updates within 5 minutes. Other drops reconnect with backoff.
5. Limits: 10 connections per user and 5,000 per instance; slow clients are disconnected rather than
   allowed to hold up others. Pings every 25 seconds keep idle connections alive through proxies.

## Adding a new service

1. Copy `services/datasource-service` as a starting point and rename the package and `artifactId`.
2. Add the module to `services/pom.xml` and its pom to `services/Dockerfile`.
3. Depend on `platform-common`: resource-server security and error handling come with it.
4. Give it its own database: add an `ensure_db` line to `infra/postgres/setup-databases.sh`, its password to
   `.env.example`, and that password to the `db-setup` service in `docker-compose.yml`.
5. Add a route in `services/api-gateway/src/main/resources/application.yml` with `TokenRelay` and the rate limiter.
6. Add the service to `docker-compose.yml` under the `app` profile.

## Before going live

These are deployment settings, not code changes:

- Serve everything over HTTPS and set `SESSION_COOKIE_SECURE=true`.
- Run Keycloak with `start` (production mode) and its own hostname; add the production redirect URLs to the realm.
- Turn on Kafka authentication and TLS (SASL_SSL) and Redis TLS.
- Keep secrets in a secrets manager, not in `.env`. Rotate `KEYCLOAK_SERVICE_CLIENT_SECRET` like any other secret; the keycloak-setup step applies the new value. Back up `DATASOURCE_SECRET_KEY`: without it, saved API credentials cannot be used.
- Set `APP_ALLOWED_ORIGINS` to the public address of the app (live connections from other origins are refused).
- If a load balancer sits in front, allow WebSocket upgrades on `/api/live` and an idle timeout above 30 seconds.
- Leave `API_SOURCES_ALLOW_PRIVATE_NETWORKS=false` and block the data source service from reaching internal networks with an egress rule.
- Set `TRACING_SAMPLING_PROBABILITY` to about 0.1 and send telemetry to a managed backend.
- Update the frontend Content-Security-Policy `form-action` to the production Keycloak address.
