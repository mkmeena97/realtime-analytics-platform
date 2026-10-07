-- API sources: connection settings, encrypted credentials and the refresh schedule.
ALTER TABLE data_sources
    ADD COLUMN api_config                TEXT,          -- URL, method, headers, records path (JSON, no secrets)
    ADD COLUMN api_secret                TEXT,          -- token, password or API key, AES-GCM encrypted
    ADD COLUMN refresh_interval_seconds  INTEGER,
    ADD COLUMN next_refresh_at           TIMESTAMPTZ,
    ADD COLUMN last_refresh_at           TIMESTAMPTZ,
    ADD COLUMN last_refresh_status       VARCHAR(10),
    ADD COLUMN last_refresh_error        VARCHAR(500),
    ADD COLUMN last_changed_at           TIMESTAMPTZ,
    ADD COLUMN content_hash              VARCHAR(64),
    ADD COLUMN etag                      VARCHAR(200),
    ADD COLUMN consecutive_failures      INTEGER       NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_data_sources_refresh_status
        CHECK (last_refresh_status IS NULL OR last_refresh_status IN ('CHANGED', 'UNCHANGED', 'FAILED')),
    ADD CONSTRAINT ck_data_sources_refresh_interval
        CHECK (refresh_interval_seconds IS NULL OR refresh_interval_seconds BETWEEN 30 AND 86400);

-- The scheduler looks for API sources that are due.
CREATE INDEX ix_data_sources_due_refresh ON data_sources (next_refresh_at) WHERE type = 'API';
