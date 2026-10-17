-- Alert rules: a number computed from a data source (e.g. total revenue), a condition, and how to notify.
CREATE TABLE alert_rules (
    id                 UUID              PRIMARY KEY,
    owner_id           VARCHAR(64)       NOT NULL,   -- Keycloak user id ("sub")
    owner_email        VARCHAR(320),                 -- where email notifications go
    name               VARCHAR(200)      NOT NULL,
    data_source_id     UUID              NOT NULL,
    data_source_name   VARCHAR(200)      NOT NULL,
    measure_column     VARCHAR(255),                 -- null: count rows
    aggregation        VARCHAR(20)       NOT NULL,
    filters            TEXT              NOT NULL,   -- JSON, same shape as chart filters
    condition          VARCHAR(20)       NOT NULL,
    threshold          DOUBLE PRECISION  NOT NULL,
    cooldown_minutes   INTEGER           NOT NULL,
    notify_email       BOOLEAN           NOT NULL,
    enabled            BOOLEAN           NOT NULL,
    state              VARCHAR(12)       NOT NULL,
    last_value         DOUBLE PRECISION,
    last_checked_at    TIMESTAMPTZ,
    last_triggered_at  TIMESTAMPTZ,
    last_error         VARCHAR(500),
    created_at         TIMESTAMPTZ       NOT NULL,
    updated_at         TIMESTAMPTZ       NOT NULL,
    version            BIGINT            NOT NULL DEFAULT 0,
    CONSTRAINT ck_alert_rules_condition CHECK (condition IN ('ABOVE', 'BELOW', 'EQUALS', 'INCREASES_BY', 'DECREASES_BY')),
    CONSTRAINT ck_alert_rules_state CHECK (state IN ('UNKNOWN', 'OK', 'TRIGGERED')),
    CONSTRAINT ck_alert_rules_cooldown CHECK (cooldown_minutes BETWEEN 0 AND 10080)
);

CREATE INDEX ix_alert_rules_owner ON alert_rules (owner_id, created_at DESC);
CREATE INDEX ix_alert_rules_source ON alert_rules (data_source_id);

-- The metric's value at every check, for trend charts. Old points are removed after the retention period.
CREATE TABLE alert_metric_points (
    id          BIGSERIAL         PRIMARY KEY,
    rule_id     UUID              NOT NULL REFERENCES alert_rules (id) ON DELETE CASCADE,
    checked_at  TIMESTAMPTZ       NOT NULL,
    value       DOUBLE PRECISION  NOT NULL
);

CREATE INDEX ix_alert_metric_points_rule ON alert_metric_points (rule_id, checked_at DESC);
CREATE INDEX ix_alert_metric_points_age ON alert_metric_points (checked_at);

-- Every time an alert fired, and how its email went.
CREATE TABLE alert_events (
    id                     UUID              PRIMARY KEY,
    rule_id                UUID              NOT NULL REFERENCES alert_rules (id) ON DELETE CASCADE,
    owner_id               VARCHAR(64)       NOT NULL,
    rule_name              VARCHAR(200)      NOT NULL,
    message                VARCHAR(1000)     NOT NULL,
    value                  DOUBLE PRECISION  NOT NULL,
    previous_value         DOUBLE PRECISION,
    triggered_at           TIMESTAMPTZ       NOT NULL,
    read_at                TIMESTAMPTZ,
    email_to               VARCHAR(320),
    email_status           VARCHAR(10)       NOT NULL,
    email_attempts         INTEGER           NOT NULL DEFAULT 0,
    email_next_attempt_at  TIMESTAMPTZ,
    email_error            VARCHAR(500),
    CONSTRAINT ck_alert_events_email CHECK (email_status IN ('NONE', 'PENDING', 'SENT', 'FAILED'))
);

CREATE INDEX ix_alert_events_owner ON alert_events (owner_id, triggered_at DESC);
CREATE INDEX ix_alert_events_unread ON alert_events (owner_id) WHERE read_at IS NULL;
CREATE INDEX ix_alert_events_email_due ON alert_events (email_next_attempt_at) WHERE email_status = 'PENDING';

-- Transactional outbox for alert events (see the data source service).
CREATE TABLE outbox_events (
    id            UUID          PRIMARY KEY,
    topic         VARCHAR(100)  NOT NULL,
    event_key     VARCHAR(100)  NOT NULL,
    event_type    VARCHAR(100)  NOT NULL,
    payload       TEXT          NOT NULL,
    created_at    TIMESTAMPTZ   NOT NULL,
    published_at  TIMESTAMPTZ
);

CREATE INDEX ix_outbox_events_unpublished ON outbox_events (created_at) WHERE published_at IS NULL;
