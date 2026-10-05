-- File sources: what was uploaded, what came out of it, and whether the original is kept.
ALTER TABLE data_sources
    ADD COLUMN file_format       VARCHAR(10),
    ADD COLUMN original_filename VARCHAR(255),
    ADD COLUMN size_bytes        BIGINT,
    ADD COLUMN row_count         BIGINT,
    ADD COLUMN keep_original     BOOLEAN       NOT NULL DEFAULT FALSE,
    ADD COLUMN error_message     VARCHAR(500),
    ADD CONSTRAINT ck_data_sources_file_format CHECK (file_format IS NULL OR file_format IN ('CSV', 'EXCEL', 'JSON'));

-- Detected columns, in file order.
CREATE TABLE data_source_columns (
    data_source_id  UUID          NOT NULL REFERENCES data_sources (id) ON DELETE CASCADE,
    position        INTEGER       NOT NULL,
    name            VARCHAR(255)  NOT NULL,
    data_type       VARCHAR(20)   NOT NULL,
    PRIMARY KEY (data_source_id, position),
    CONSTRAINT ck_data_source_columns_type CHECK (data_type IN ('TEXT', 'INTEGER', 'DECIMAL', 'BOOLEAN', 'DATE', 'TIMESTAMP'))
);

-- Transactional outbox: events are written in the same transaction as the change they describe,
-- then relayed to Kafka. No event is lost if Kafka is briefly unavailable.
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
