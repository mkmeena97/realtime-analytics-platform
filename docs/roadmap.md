# Analytics Dashboard Roadmap

Built from Version 2 of the plan. Durations are estimates for one full-time developer and have not been checked against a real team or start date. Weeks count from the day work starts.

| Phase | Weeks | Outcome |
|---|---|---|
| 1. Foundation (MVP) | 1-5 | Upload a file, build a chart, save it. |
| 2. Live data and dashboards | 6-12 | API sources and dashboards that update on their own. |
| 3. Alerts, reporting, and drill-down | 13-18 | Alert rules, notifications, scheduled reports, drill-down. |
| 4. Scale and intelligence | 19-26 (indicative) | Event streams, multi-tenant, AI insights, predictions. |

## Phase 1: Foundation (MVP) (Weeks 1-5)

A user can log in, upload a file, build a basic chart from it, and find that chart saved.

| Work item | Weeks | Scope |
|---|---|---|
| Project setup | 1 | Spring Boot on Java 25 with an Actuator health endpoint, React built with Vite, PostgreSQL with Flyway migrations, and a Docker skeleton with a build pipeline. |
| Authentication and roles | 1-2 | Login, JWT tokens, and Admin, Analyst, and Viewer roles. |
| File sources and Parquet conversion | 2-3 | CSV, Excel, and JSON parsing, column and data type detection, conversion to Parquet in file storage. |
| Data preview and dynamic table | 3-4 | Pagination, sorting, search, and column filtering, all run on the backend. |
| Analytics engine | 3-4 | DuckDB query generation for group-by and basic aggregations over Parquet. |
| Basic charts and saved settings | 4-5 | Bar, line, pie, and KPI card. Chart settings saved in PostgreSQL. |

**Depends on:** Nothing. This phase starts the project.

**Done when:** Upload a CSV, Excel, or JSON file, build a chart from it, log out, log back in, and the chart is still there.

## Phase 2: Live data and dashboards (Weeks 6-12)

Dashboards built on external APIs update on their own when the data changes.

| Work item | Weeks | Scope |
|---|---|---|
| API sources | 6-7 | Connector, test call, column mapping, and encrypted credentials. **Done.** |
| Scheduled refresh | 7-8 | Scheduled refresh per source, change detection by content hash or ETag, retries. **Done**, built into the data source service rather than a separate Sync Service. |
| Live push to dashboards | 8-9 | WebSocket channel that sends recomputed chart data to open dashboards. **Done**: the realtime service tells open pages what changed and they reload the new data. |
| Dashboard builder | 9-10 | Widgets, drag-and-resize layout built with react-grid-layout, saving and sharing. **Done**, with our own grid instead of react-grid-layout (no extra dependency, keyboard support). Sharing is view only, with specific users by email. |
| Filters, aggregations, and chart customization | 9-11 | Advanced aggregations, the remaining chart types, titles, colors, formats, Top N. **Done**: area, scatter and table charts, series split with stacking, number formats, colours, labels and axis titles. |
| DOCX, Markdown, and TXT sources | 11 | Table extraction from Word and Markdown files, delimited text. **Done.** |
| Dark and light themes | 12 | A theme switch for the whole product, applied to pages, tables, and charts. **Done.** |

**Depends on:** The analytics engine and saved chart settings from Phase 1.

**Done when:** A dashboard on an API source shows new values within one refresh interval of the API data changing, with no page reload.

## Phase 3: Alerts, reporting, and drill-down (Weeks 13-18)

Users are told when a metric crosses a limit, can receive dashboards on a schedule, and can click into a chart to see the detail behind it.

| Work item | Weeks | Scope |
|---|---|---|
| Aggregated history and trend charts | 13 | One stored point per metric per interval, with automatic clean-up after the retention period. **Done.** |
| Alert rules and evaluation | 13-14 | Above, below, equal, and percentage-change conditions, with a cool-down period. **Done.** |
| Notifications and alert history | 14-15 | In-app notifications over WebSocket, email, and a record of every triggered alert. **Done.** |
| Scheduled reports | 15-16 | A dashboard emailed at a set time. **Done**: daily, weekdays, weekly or monthly in the owner's time zone, charts as pictures, optional PDF, test sends, send history. |
| Export | 16 | CSV, Excel, and PDF export of tables and dashboards. **Done**, plus chart pictures (PNG) and chart data. |
| Drill-down analytics | 17-18 | Click a bar, slice, or point to see the next level of detail, such as from region to city, with a path back up. **Done**, also for table rows and on shared dashboards. |

**Depends on:** The Sync Service from Phase 2, which triggers alert checks when data changes. Drill-down builds on the filters from Phase 2.

**Done when:** A user sets a threshold on a metric and receives an email and an in-app notification when the metric crosses it.

## Phase 4: Scale and intelligence (Weeks 19-26, indicative)

Instant updates from event streams, support for several organizations, AI-assisted insight, and predictions.

| Work item | Weeks | Scope |
|---|---|---|
| Webhooks | 19 | Sources push changes to the platform for instant updates. **Done**: webhook data sources (add or replace) and refresh-now webhooks for API sources. |
| Kafka integration | 19-21 | Continuous event streams from applications, IoT devices, and logs. |
| Slack and Teams notifications | 21 | Alert delivery to team channels by webhook. |
| Multi-tenant support and audit logging | 22-23 | Separate organizations on one installation, with a record of who did what. |
| AI insights | 23-24 | Automatic summaries and anomaly hints on dashboards. |
| Machine learning predictions | 25-26 | Forecast lines on trend charts, based on the stored metric history. |

**Depends on:** A stable core product from Phases 1 to 3. The order inside this phase can change.

**Done when:** Not set. Each item in this phase can ship on its own.

## Decisions needed along the way

| Decision | Needed by | Default |
|---|---|---|
| Keep or discard the original uploaded file after Parquet conversion | Week 2 | Discard it |
| Confirm DuckDB as the analytics engine | Week 3 | Use DuckDB |
| Default refresh interval for API sources | Week 7 | 30 seconds |
| Read DOCX, Markdown, and TXT for tables only | Week 11 | Tables only |
| History interval and retention period | Week 13 | 5 minutes, kept 30 days |
