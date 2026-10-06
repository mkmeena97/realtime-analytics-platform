package com.analytics.common.storage;

import java.nio.file.Path;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Where a data source's files live, shared by every service that reads them:
 * {@code {base}/{ownerId}/{sourceId}/data.parquet}. Owner ids are validated and source ids are
 * UUIDs, so no input can point outside the base folder.
 */
public final class StorageLayout {

    public static final String DATA_FILE = "data.parquet";
    public static final String ORIGINAL_FILE = "original.bin";

    private static final Pattern SAFE_OWNER = Pattern.compile("[A-Za-z0-9-]{1,64}");

    private StorageLayout() {
    }

    public static Path sourceDir(Path baseDir, String ownerId, UUID sourceId) {
        if (ownerId == null || !SAFE_OWNER.matcher(ownerId).matches()) {
            throw new IllegalArgumentException("Unexpected owner id format");
        }
        Path base = baseDir.toAbsolutePath().normalize();
        Path dir = base.resolve(ownerId).resolve(sourceId.toString()).normalize();
        if (!dir.startsWith(base)) {
            throw new IllegalArgumentException("Path outside storage");
        }
        return dir;
    }

    public static Path dataFile(Path baseDir, String ownerId, UUID sourceId) {
        return sourceDir(baseDir, ownerId, sourceId).resolve(DATA_FILE);
    }
}
