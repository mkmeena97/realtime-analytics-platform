package com.analytics.datasource.storage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

/**
 * Where converted data and kept originals live. Local disk in development; an S3 implementation
 * can replace this without touching the rest of the service.
 */
public interface FileStorage {

    /** Moves a finished local file into storage under the given source, replacing any previous version. */
    void put(String ownerId, UUID sourceId, StoredFile kind, Path localFile) throws IOException;

    Optional<InputStream> open(String ownerId, UUID sourceId, StoredFile kind) throws IOException;

    void delete(String ownerId, UUID sourceId, StoredFile kind) throws IOException;

    /** Removes everything stored for a source. */
    void deleteAll(String ownerId, UUID sourceId) throws IOException;

    /** Path that the analytics engine reads (DuckDB reads Parquet directly). */
    Path localPath(String ownerId, UUID sourceId, StoredFile kind);

    enum StoredFile {
        DATA(com.analytics.common.storage.StorageLayout.DATA_FILE),
        ORIGINAL(com.analytics.common.storage.StorageLayout.ORIGINAL_FILE);

        private final String fileName;

        StoredFile(String fileName) {
            this.fileName = fileName;
        }

        public String fileName() {
            return fileName;
        }
    }
}
