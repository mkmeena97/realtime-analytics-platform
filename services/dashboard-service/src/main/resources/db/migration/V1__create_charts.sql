-- Saved charts. The config holds what to show (dimension, measures, filters, sort, limit) as JSON;
-- the data itself is always computed live by the analytics service.
CREATE TABLE charts (
    id              UUID          PRIMARY KEY,
    owner_id        VARCHAR(64)   NOT NULL,   -- Keycloak user id ("sub")
    name            VARCHAR(200)  NOT NULL,
    data_source_id  UUID          NOT NULL,
    chart_type      VARCHAR(10)   NOT NULL,
    config          TEXT          NOT NULL,
    created_at      TIMESTAMPTZ   NOT NULL,
    updated_at      TIMESTAMPTZ   NOT NULL,
    version         BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT ck_charts_type CHECK (chart_type IN ('BAR', 'LINE', 'PIE', 'KPI'))
);

CREATE INDEX ix_charts_owner_updated ON charts (owner_id, updated_at DESC);
CREATE INDEX ix_charts_owner_source ON charts (owner_id, data_source_id);
