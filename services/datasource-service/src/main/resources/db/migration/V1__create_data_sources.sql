-- Data sources registered by users. Only the definition lives here; the data itself is kept
-- in Parquet files (uploads) or the Redis cache (APIs), never in this database.
CREATE TABLE data_sources (
    id          UUID          PRIMARY KEY,
    owner_id    VARCHAR(64)   NOT NULL,   -- Keycloak user id ("sub")
    name        VARCHAR(200)  NOT NULL,
    type        VARCHAR(10)   NOT NULL,
    status      VARCHAR(20)   NOT NULL,
    created_at  TIMESTAMPTZ   NOT NULL,
    updated_at  TIMESTAMPTZ   NOT NULL,
    version     BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT ck_data_sources_type   CHECK (type IN ('FILE', 'API')),
    CONSTRAINT ck_data_sources_status CHECK (status IN ('PENDING', 'READY', 'FAILED'))
);

CREATE INDEX ix_data_sources_owner_created ON data_sources (owner_id, created_at DESC);
