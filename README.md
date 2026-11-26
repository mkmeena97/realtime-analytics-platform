# Real-Time Analytics Platform

A self-service analytics platform: connect files or APIs, build charts, and watch dashboards update live.

- [docs/architecture.md](docs/architecture.md): services, security model, how to add a service
- [docs/roadmap.md](docs/roadmap.md): phased plan

## Stack

| Part | Technology |
|---|---|
| Services | Java 25, Spring Boot 4.1, Spring Cloud Gateway, Spring Security (OAuth2), Spring Data JPA, Flyway |
| Identity | Keycloak 26 (OIDC, PKCE, RS256 tokens) |
| Frontend | React 19, Vite, Material UI |
| Data | PostgreSQL 17 (one database per service), Redis 7, Kafka 4 |
| Observability | OpenTelemetry, Grafana (Tempo, Prometheus, Loki) |
| CI | GitHub Actions, Testcontainers |

## Repository layout

```
services/
  pom.xml                 Parent build for all services
  platform-common/        Shared security and error handling
  api-gateway/            Login, session cookie, routing, rate limits
  datasource-service/     Uploads, Parquet conversion, data source metadata
  analytics-service/      Query engine (DuckDB): tables and chart aggregations
  dashboard-service/      Saved charts and dashboards
  realtime-service/       Live updates to open pages (WebSocket)
  alert-service/          Alerts, scheduled reports, dashboard PDF and Excel downloads, email
  Dockerfile              One image recipe for every service
frontend/                 React app
infra/
  keycloak/               Realm: roles, client, password and lockout policy
  postgres/               Creates one database per service
docker-compose.yml        Local environment
.env.example              Template for local secrets (copy to .env)
```

## Prerequisites

- JDK 25, Maven 3.9+, Git
- Node.js 22.12 or newer (Vite does not run on Node 20.18 or older)
- Docker Desktop with at least 6 GB of memory assigned

## Quick start on Windows

After the one-time setup below (prerequisites and `.env`), three scripts in the project root do the rest:

| Script | What it does |
|---|---|
| `dev-start.bat` | Checks prerequisites, starts Docker services, waits for Keycloak, builds, starts the gateway, the data source service and the frontend in their own windows, then opens the app |
| `dev-start.bat nobuild` | Same, without rebuilding the Java services |
| `dev-stop.bat` | Closes the service windows and stops the Docker containers (data is kept) |
| `dev-stop.bat clean` | Same, and deletes all local data, including uploads in `%USERPROFILE%\.analytics-platform`, after you type DELETE |
| `run-tests.bat` | Runs every service and frontend test, as CI does (`services` or `frontend` to run one part) |

## Local setup

1. **Create `.env`** from the template and replace every `change-me`:

   ```bash
   cp .env.example .env
   ```

   Generate the gateway client secret with `openssl rand -hex 32`.
   Set `ANALYTICS_ADMIN_EMAIL` to your email; that becomes your first Admin login.

2. **Start the infrastructure** (PostgreSQL, Redis, Kafka, Keycloak, Grafana):

   ```bash
   docker compose up -d
   docker compose ps          # wait until keycloak shows "healthy" (about a minute the first time)
   ```

3. **Start the services**, each in its own terminal:

   ```bash
   cd services
   mvn install -DskipTests                      # once, builds platform-common
   mvn -pl api-gateway spring-boot:run
   mvn -pl datasource-service spring-boot:run
   mvn -pl alert-service spring-boot:run        # likewise analytics-, dashboard- and realtime-service
   ```

4. **Start the frontend:**

   ```bash
   cd frontend
   npm install
   npm run dev
   ```

5. **Open <http://localhost:5173>.** You are sent to the Keycloak sign-in page. Use `ANALYTICS_ADMIN_EMAIL`
   and `ANALYTICS_ADMIN_PASSWORD`; Keycloak then asks you to choose your own password (12+ characters).

### Run everything in Docker

```bash
docker compose --profile app up -d --build
```

Then open <http://localhost:3000>.

### Useful addresses

| What | Address |
|---|---|
| App (dev) | <http://localhost:5173> |
| Keycloak admin console | <http://localhost:8180/admin> (`KEYCLOAK_ADMIN_USERNAME` / `KEYCLOAK_ADMIN_PASSWORD`) |
| Email inbox (Mailpit, catches every email locally) | <http://localhost:8025> |
| Grafana (traces, metrics, logs) | <http://localhost:3001> (`GRAFANA_ADMIN_USER` / `GRAFANA_ADMIN_PASSWORD`) |

### Starting over

`docker compose down -v` deletes all local data, including Keycloak users. The databases and the
Keycloak realm are created again on the next `docker compose up -d`.

## Publishing it

**From this PC, free:** double-click `start-public.bat`. It publishes the platform at a public
`https://....trycloudflare.com` address through a Cloudflare quick tunnel (no account, card, router or
firewall changes) while the PC is on; `stop-public.bat` stops it. Details in
[deploy/README.md](deploy/README.md).

**On a server:** [deploy/README.md](deploy/README.md) also walks through running the platform on one free Oracle Cloud
server: Docker Compose with `deploy/docker-compose.prod.yml` on top, Caddy in front for automatic
HTTPS (a free `sslip.io` address when there is no domain), Keycloak in production mode, and scripts
to set up the server (`server-setup.sh`), write strong settings (`make-env.sh`), update
(`deploy.sh`) and back up (`backup.sh`).

## Tests

```bash
cd services && mvn verify        # needs Docker running: integration tests use real PostgreSQL
cd frontend && npx vitest run
```

## API

All paths go through the gateway and need a signed-in session.

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/me` | The signed-in user and roles |
| GET | `/api/datasources` | Your data sources |
| GET | `/api/datasources/{id}` | One data source, with its detected columns |
| POST | `/api/datasources/upload` | Upload a CSV, Excel or JSON file (Analyst, Admin) |
| GET | `/api/datasources/{id}/original` | Download the original file, if it was kept |
| DELETE | `/api/datasources/{id}/original` | Permanently discard the kept original (Analyst, Admin) |
| DELETE | `/api/datasources/{id}` | Delete a data source and its files (Analyst, Admin) |
| POST | `/api/datasources/api/test` | Call an API once and preview its records; nothing is saved (Analyst, Admin) |
| POST | `/api/datasources/api` | Connect an API as a data source (Analyst, Admin) |
| GET, PUT | `/api/datasources/{id}/api` | Read or change an API connection; the secret is never returned (Analyst, Admin) |
| POST | `/api/datasources/{id}/refresh` | Fetch an API again now instead of waiting for its schedule (Analyst, Admin) |
| POST | `/api/analytics/sources/{id}/rows` | A page of rows with sorting, search and filters |
| POST | `/api/analytics/sources/{id}/aggregate` | Grouped totals for charts and KPI cards |
| GET | `/api/charts` | Your saved charts (optionally `?dataSourceId=`) |
| POST | `/api/charts` | Save a chart (Analyst, Admin) |
| GET, PUT, DELETE | `/api/charts/{id}` | Read, change (with `version`) or delete a chart |
| GET | `/api/dashboards` | Your dashboards |
| POST | `/api/dashboards` | Create a dashboard (Analyst, Admin) |
| GET, PUT, DELETE | `/api/dashboards/{id}` | Read a dashboard with its charts; save its layout (with `version`); delete it |
| GET, POST | `/api/dashboards/{id}/shares` | Who a dashboard is shared with; share it with a user by email (owner) |
| DELETE | `/api/dashboards/{id}/shares/{userId}` | Stop sharing with someone (owner) |
| POST | `/api/dashboards/starters` | Create the overview dashboards still missing for your ready data sources, and list them |
| GET | `/api/dashboards/shared` | Dashboards shared with you |
| GET | `/api/dashboards/shared/{id}` | A dashboard shared with you (view only) |
| POST | `/api/dashboards/shared/{id}/widgets/{widgetId}/data` | The data of one chart on a dashboard shared with you |
| GET (WebSocket) | `/api/live` | Live updates: tells open pages when their data changed |
| POST | `/logout` | Sign out of the app and Keycloak |

### File uploads

- Formats: CSV (any common delimiter, UTF-8), Excel `.xlsx`/`.xls` (one sheet per upload), JSON
  (array of objects or one object per line; nested objects become `parent.child` columns),
  Word `.docx` and Markdown `.md` (a table in the document: column names in its first row; choose
  the table by number, default the first one with data) and text `.txt`/`.tsv` (values separated
  by tabs, commas, semicolons or `|`, detected automatically).
- Limits: 100 MB per file (Excel and Word 50 MB), 5 million rows, 1,000 columns. All configurable.
- The file's real content must match its extension; anything else is rejected before processing.
- Uploads are converted in the background to compressed Parquet; column names and types
  (text, integer, decimal, boolean, date, timestamp) are detected automatically.
- **Keeping the original is the user's choice** at upload time (off by default). A kept original can
  be downloaded or discarded later; once discarded it cannot be recovered.
- Each conversion runs in a sandboxed DuckDB that can only see its own working folder.

### API sources

- Any REST API that returns JSON, called with GET or POST, extra headers and one of: no
  authentication, bearer token, user name and password, or an API key in a header or the URL.
- **Test connection** calls the API once and shows the columns and first rows. If the records path is
  left empty, the largest list of records in the response is found automatically (e.g. `data.items`),
  both when testing and on the first fetch, and the path found is saved with the connection.
- Refreshed on a schedule from every 30 seconds to once a day. New data is stored only when it
  changed (the API's ETag, or a fingerprint of the records); a change publishes `DataSourceRefreshed`.
- If a refresh fails, the last good data stays available, the reason is shown, and retries slow down
  (double the interval per failure, up to an hour).
- Tokens, passwords and keys are encrypted with AES-256-GCM using `DATASOURCE_SECRET_KEY` and are
  never sent back to the browser. Changing that key makes saved credentials unreadable.
- For safety, API addresses on localhost or private networks are refused. To test against an API on
  your own computer, set `API_SOURCES_ALLOW_PRIVATE_NETWORKS=true` in `.env` (development only).
- Limits: 20 MB per answer, 30 seconds per call, 100 connected APIs per user.

### Webhooks

- **Receive by webhook** (Data sources page) creates a data source that other systems push records
  to: an app, a script, a device, or a tool like Zapier. Each delivery shows up in charts within a
  few seconds. Choose **Add each delivery** for events (orders, readings; the newest 5 million rows
  are kept) or **Replace the data each time** for snapshots (stock levels, a price list).
- Send a POST to the webhook address with the token in the `X-Webhook-Token` header (or `?token=`
  for senders that cannot set headers) and JSON as the body: one record, a list of records, or
  `{"records": [...]}`. Up to 10,000 records or 5 MB per delivery. Every record gets a
  `received_at` time. New fields become new columns.
- An **API source** can have a webhook too (⋮ → Refresh webhook): a POST to it fetches the API again
  within seconds, instead of waiting for the next scheduled refresh.
- The token is shown once and only its hash is stored; **Create a new token** replaces it at once.
  Deliveries are limited per webhook (10 per second, bursts of 50).

```powershell
Invoke-RestMethod -Method Post -Uri "http://localhost:5173/api/hooks/<source id>" `
  -Headers @{"X-Webhook-Token"="<token>"} -ContentType "application/json" `
  -Body '[{"sensor": "A", "temperature": 21.5}]'
```

| Method | Path | Description |
|---|---|---|
| POST | `/api/hooks/{id}` | A delivery (no login; the token is the credential). 202 Accepted |
| POST | `/api/datasources/push` | Create a webhook source: `{name, mode: APPEND\|REPLACE}`; returns the token once |
| POST, DELETE | `/api/datasources/{id}/hook-token` | New token (old one stops working), or turn an API source's webhook off |

### Home and overview dashboards

- The home page is a dashboard. Pick any of your own or shared dashboards from its title; the last
  one you viewed opens next time.
- Every data source gets one **overview dashboard** as soon as it is ready, built from its columns
  (up to 16 charts, each named for what it shows):
  - headline numbers: number of rows, total and average of the main number, totals of other numbers;
  - with a date: the main number by month, the same split by the main category (stacked), rows by
    month and the other numbers by month;
  - for each category (up to four): its biggest groups (bar) and its share of rows (pie);
  - with two numbers: how they relate per group (scatter); and a top-10 table.
  Id columns and text that is usually unique per row (names, emails, notes) are left out.
- The overview's charts and layout are ordinary ones: change, add, remove or share anything. A deleted
  overview is not created again; deleting the data source removes its overview.
- New users see a short guide to upload a file or connect an API.

### Charts

- Types: bar (vertical or horizontal), line, area, pie, scatter, table and KPI card.
- **Split into series** (bar, line, area): a second column turns each group into several series, for
  example revenue per month split by region, stacked or side by side. The biggest 3, 5 or 7 series
  get their own colour; the rest are combined into a grey "Other", computed from the rows.
- **Scatter**: one point per group, with two values (across and up), for example orders against
  revenue per customer.
- **Look and format**: numbers as plain, short (1.2K), currency (INR, USD, EUR, ...) or percent,
  fixed decimals, values written on the chart, a colour from the platform palette, legend, stacking,
  horizontal bars and axis titles. Colours come from a fixed, colour-blind-checked palette and stay
  with their series when the data changes.
- **Drill down**: click a bar, slice, point or table row to see that group in more detail. A chart
  over time goes from year to quarter, month and day by itself; for other charts, add up to three
  levels under **Drill down** in the chart builder (for example region, then city, then store).
  The line above the chart (All region › North › Pune) takes you back up. Overview dashboards drill
  from each category into the others. On a shared dashboard viewers can follow the chart's levels,
  and nothing else of the owner's data.

### Dashboards

- A dashboard is a page of your saved charts on a 12-column grid. **Edit layout** lets you add charts,
  drag them by ⠿, resize them by the corner, and remove them; **Save** stores the layout.
- Everything also works with the keyboard: Tab to a chart, arrow keys to move it, Shift + arrow keys
  to resize it. On narrow screens the charts are shown one under another.
- Charts on a dashboard update live like everywhere else. Deleting a chart (or its data source)
  removes it from every dashboard.
- If the same dashboard was saved in another window meanwhile, saving is refused instead of
  overwriting it. Up to 30 charts per dashboard and 200 dashboards per user.

### Sharing dashboards

- **Share** on a dashboard adds people by email. They must already have an account (Admins invite
  users in Keycloak). They find it under **Dashboards → Shared with me**, view only, with live updates.
- They see that dashboard's charts and their data, nothing else: not your data sources, your other
  charts, or the raw rows, and they cannot change anything. Removing someone takes effect at once.
- Their pages load chart data through the dashboard service, which checks the share on every request
  and then asks for the data on your behalf with its own service login (see docs/architecture.md).

### Alerts

**Alerts** in the sidebar (Analysts and Admins) lists your alerts, their current value and status, and
what fired recently. An alert watches one number (a count, total, average, minimum or maximum, with
optional filters) in one data source and fires when it goes above, below or equals a limit, or rises
or falls by a percentage since the previous check. It is checked as soon as its data changes (an
upload, or an API refresh with new data), and once when it is saved. "Alert me about this" in the menu
of a number chart on a dashboard creates one with that chart's number already filled in.

When an alert fires you get a pop-up in any open page, a red count next to **Alerts**, and, if you
chose so, an email. While the condition stays true it fires again only after the cool-down you chose
(one hour by default). Clicking an alert shows its value at every check over the last 30 days with
the limit drawn across. Values are kept for 90 days and fired alerts for a year.

Locally, emails go to Mailpit: open <http://localhost:8025> to read them. To send real email, set
`SMTP_HOST`, `SMTP_PORT` and the SMTP login settings in `.env` (see `.env.example`).

| Method | Path | Description |
|---|---|---|
| GET, POST | `/api/alerts/rules` | List or create alerts |
| GET, PUT, DELETE | `/api/alerts/rules/{id}` | One alert (PUT needs the `version` you edited) |
| POST | `/api/alerts/rules/{id}/check` | Check now |
| GET | `/api/alerts/rules/{id}/history?days=30` | Value at each check |
| GET | `/api/alerts/events?ruleId=&limit=` | Fired alerts, newest first |
| GET | `/api/alerts/events/unread-count` | `{ "count": n }` |
| POST | `/api/alerts/events/read` | Mark all as read |

### Scheduled reports

**Reports** in the sidebar (Analysts and Admins) emails a dashboard on a schedule: every day, every
weekday, one day a week or one day a month, at a time in your time zone. The email has the number
cards, every chart as a picture and tables as tables, plus a link to the dashboard; it can also carry
the dashboard as a PDF. Each person on the list (up to 20) gets their own email, so nobody sees who
else gets it. **Send me a test** sends it to you only; **Send to everyone now** sends it out of
schedule (at most once every five minutes). Every send is listed with its result. If the mail
server is down the send is tried again after 5 and 10 minutes; if the dashboard is deleted the
report turns itself off. You can also start a report from a dashboard with **Schedule email**.

Locally, the emails arrive in Mailpit (<http://localhost:8025>).

| Method | Path | Description |
|---|---|---|
| GET, POST | `/api/reports` | List or create reports |
| GET, PUT, DELETE | `/api/reports/{id}` | One report (PUT needs the `version` you edited) |
| POST | `/api/reports/{id}/send?to=me\|everyone` | Send now |
| GET | `/api/reports/{id}/runs` | The last 20 sends |

### Downloads

- **Tables**: **Download** on a data source's table gives CSV or Excel of every row that matches the
  search and filters, in the table's order (up to 1,000,000 rows).
- **Charts**: the ⋮ menu of a chart on a dashboard downloads the picture (PNG) or, for your own
  charts, the numbers behind it (CSV or Excel).
- **Dashboards**: **Download** on a dashboard gives a PDF (every chart, ready to print or send) or an
  Excel file (a summary sheet plus one sheet with the numbers behind each chart). People a
  dashboard is shared with can download it too.

CSV files start with a byte-order mark so Excel reads accents correctly, and text that a spreadsheet
would run as a formula is written with a leading apostrophe.

| Method | Path | Description |
|---|---|---|
| POST | `/api/analytics/sources/{id}/rows/export?format=csv\|xlsx` | Table rows; body: `sort`, `search`, `filters` |
| POST | `/api/analytics/sources/{id}/aggregate/export?format=csv\|xlsx&name=` | A chart's numbers; body: the chart's settings |
| GET | `/api/reports/dashboards/{id}/export?format=pdf\|xlsx&zone=` | A whole dashboard |

### Light and dark theme

The ☀ / ☾ / ◐ button in the top bar switches between Light, Dark and Match my device. The choice is
remembered in this browser, and pages, tables and charts switch together; charts use colour steps
made for each mode rather than an automatic inversion.

### Live updates

Open pages keep one WebSocket connection (`/api/live`). When a data source's data changes (an upload
finishes, or an API refresh finds new data), the owner's open charts, tables and source list reload by
themselves, usually within a second. The **Live** dot in the top bar shows the connection; if it drops,
the page reconnects automatically and reloads anything it may have missed. Only "what changed" is
pushed; the data itself is always loaded through the normal, permission-checked API.
