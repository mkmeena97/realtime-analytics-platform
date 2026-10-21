-- Scheduled reports: a dashboard emailed at a set time.
CREATE TABLE report_schedules (
    id                 UUID          PRIMARY KEY,
    owner_id           VARCHAR(64)   NOT NULL,   -- Keycloak user id ("sub")
    owner_name         VARCHAR(200),
    dashboard_id       UUID          NOT NULL,
    dashboard_name     VARCHAR(200)  NOT NULL,   -- refreshed on every send
    frequency          VARCHAR(10)   NOT NULL,
    time_of_day        VARCHAR(5)    NOT NULL,   -- HH:mm in time_zone
    day_of_week        INTEGER,                  -- 1 = Monday ... 7 = Sunday, for WEEKLY
    day_of_month       INTEGER,                  -- 1-28, for MONTHLY
    time_zone          VARCHAR(64)   NOT NULL,
    recipients         TEXT          NOT NULL,   -- JSON array of email addresses
    note               VARCHAR(500),
    enabled            BOOLEAN       NOT NULL,
    next_run_at        TIMESTAMPTZ,
    lease_until        TIMESTAMPTZ,              -- set while a sender works on it, so it is sent once
    attempts           INTEGER       NOT NULL DEFAULT 0,
    last_run_at        TIMESTAMPTZ,
    last_status        VARCHAR(10),
    last_error         VARCHAR(500),
    last_manual_at     TIMESTAMPTZ,
    created_at         TIMESTAMPTZ   NOT NULL,
    updated_at         TIMESTAMPTZ   NOT NULL,
    version            BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT ck_report_frequency CHECK (frequency IN ('DAILY', 'WEEKDAYS', 'WEEKLY', 'MONTHLY')),
    CONSTRAINT ck_report_day_of_week CHECK (day_of_week IS NULL OR day_of_week BETWEEN 1 AND 7),
    CONSTRAINT ck_report_day_of_month CHECK (day_of_month IS NULL OR day_of_month BETWEEN 1 AND 28),
    CONSTRAINT ck_report_status CHECK (last_status IS NULL OR last_status IN ('SENT', 'PARTIAL', 'FAILED'))
);

CREATE INDEX ix_report_schedules_owner ON report_schedules (owner_id, created_at DESC);
CREATE INDEX ix_report_schedules_due ON report_schedules (next_run_at) WHERE enabled;
CREATE INDEX ix_report_schedules_dashboard ON report_schedules (dashboard_id);

-- Every send, scheduled or by hand.
CREATE TABLE report_runs (
    id               UUID          PRIMARY KEY,
    schedule_id      UUID          NOT NULL REFERENCES report_schedules (id) ON DELETE CASCADE,
    started_at       TIMESTAMPTZ   NOT NULL,
    finished_at      TIMESTAMPTZ   NOT NULL,
    status           VARCHAR(10)   NOT NULL,
    manual           BOOLEAN       NOT NULL,
    recipient_count  INTEGER       NOT NULL,
    chart_count      INTEGER       NOT NULL,
    error            VARCHAR(500),
    CONSTRAINT ck_report_runs_status CHECK (status IN ('SENT', 'PARTIAL', 'FAILED'))
);

CREATE INDEX ix_report_runs_schedule ON report_runs (schedule_id, started_at DESC);
