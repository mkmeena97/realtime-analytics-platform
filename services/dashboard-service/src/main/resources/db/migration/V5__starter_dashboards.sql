-- The overview dashboard created automatically for each data source. The row stays when the user
-- deletes that dashboard, so it is never created again against their wishes.
CREATE TABLE starter_dashboards (
    owner_id        VARCHAR(64)  NOT NULL,
    data_source_id  UUID         NOT NULL,
    dashboard_id    UUID,
    created_at      TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (owner_id, data_source_id)
);
