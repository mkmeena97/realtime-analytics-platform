-- Dashboards: a named page of saved charts laid out on a 12-column grid.
CREATE TABLE dashboards (
    id           UUID           PRIMARY KEY,
    owner_id     VARCHAR(64)    NOT NULL,   -- Keycloak user id ("sub")
    name         VARCHAR(200)   NOT NULL,
    description  VARCHAR(1000),
    created_at   TIMESTAMPTZ    NOT NULL,
    updated_at   TIMESTAMPTZ    NOT NULL,
    version      BIGINT         NOT NULL DEFAULT 0
);

CREATE INDEX ix_dashboards_owner_updated ON dashboards (owner_id, updated_at DESC);

-- One row per chart on a dashboard. Deleting a chart (or its data source) removes it from every
-- dashboard automatically.
CREATE TABLE dashboard_widgets (
    dashboard_id  UUID     NOT NULL REFERENCES dashboards (id) ON DELETE CASCADE,
    widget_id     UUID     NOT NULL,
    chart_id      UUID     NOT NULL REFERENCES charts (id) ON DELETE CASCADE,
    grid_x        INTEGER  NOT NULL,
    grid_y        INTEGER  NOT NULL,
    grid_w        INTEGER  NOT NULL,
    grid_h        INTEGER  NOT NULL,
    PRIMARY KEY (dashboard_id, widget_id),
    CONSTRAINT ck_widget_grid CHECK (grid_x >= 0 AND grid_w >= 1 AND grid_x + grid_w <= 12
                                     AND grid_y >= 0 AND grid_h >= 1 AND grid_h <= 24)
);

CREATE INDEX ix_dashboard_widgets_chart ON dashboard_widgets (chart_id);
