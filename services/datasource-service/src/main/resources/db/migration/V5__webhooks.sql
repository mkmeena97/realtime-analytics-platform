-- Webhooks: a data source can receive data pushed to it (PUSH), and an API source can be told to
-- refresh now. Both use a secret token; only its SHA-256 hash is stored.
ALTER TABLE data_sources DROP CONSTRAINT ck_data_sources_type;
ALTER TABLE data_sources ADD CONSTRAINT ck_data_sources_type CHECK (type IN ('FILE', 'API', 'PUSH'));

ALTER TABLE data_sources
    ADD COLUMN hook_token_hash VARCHAR(64),
    ADD COLUMN hook_token_hint VARCHAR(8),       -- last characters, so people can tell tokens apart
    ADD COLUMN push_mode       VARCHAR(10),      -- PUSH: APPEND adds each delivery, REPLACE keeps the latest
    ADD COLUMN last_push_at    TIMESTAMPTZ,
    ADD CONSTRAINT ck_data_sources_push_mode CHECK (push_mode IS NULL OR push_mode IN ('APPEND', 'REPLACE'));

-- Deliveries waiting to be added to the data. Kept in the database, so every instance can receive
-- and any one can apply them; applied deliveries are deleted.
CREATE TABLE push_batches (
    id            BIGSERIAL     PRIMARY KEY,
    source_id     UUID          NOT NULL REFERENCES data_sources (id) ON DELETE CASCADE,
    received_at   TIMESTAMPTZ   NOT NULL,
    record_count  INTEGER       NOT NULL,
    payload       TEXT          NOT NULL        -- JSON array of the delivered records
);

CREATE INDEX ix_push_batches_source ON push_batches (source_id, id);
