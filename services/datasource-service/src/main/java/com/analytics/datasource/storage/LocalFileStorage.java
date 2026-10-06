package com.analytics.datasource.storage;

import com.analytics.common.storage.StorageLayout;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.FileSystemUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.UUID;

/**
 * Stores files on local disk using the shared {@link StorageLayout}, so other services (the
 * analytics engine) find the same files.
 */
@Component
public class LocalFileStorage implements FileStorage {

    private final Path baseDir;

    public LocalFileStorage(@Value("${app.storage.base-dir}") String baseDir) throws IOException {
        this.baseDir = Path.of(baseDir).toAbsolutePath().normalize();
        Files.createDirectories(this.baseDir);
    }

    @Override
    public void put(String ownerId, UUID sourceId, StoredFile kind, Path localFile) throws IOException {
        Path target = localPath(ownerId, sourceId, kind);
        Files.createDirectories(target.getParent());
        Path temp = target.resolveSibling(kind.fileName() + ".tmp");
        Files.copy(localFile, temp, StandardCopyOption.REPLACE_EXISTING);
        Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    @Override
    public Optional<InputStream> open(String ownerId, UUID sourceId, StoredFile kind) throws IOException {
        Path path = localPath(ownerId, sourceId, kind);
        return Files.isRegularFile(path) ? Optional.of(Files.newInputStream(path)) : Optional.empty();
    }

    @Override
    public void delete(String ownerId, UUID sourceId, StoredFile kind) throws IOException {
        Files.deleteIfExists(localPath(ownerId, sourceId, kind));
    }

    @Override
    public void deleteAll(String ownerId, UUID sourceId) throws IOException {
        FileSystemUtils.deleteRecursively(StorageLayout.sourceDir(baseDir, ownerId, sourceId));
    }

    @Override
    public Path localPath(String ownerId, UUID sourceId, StoredFile kind) {
        return StorageLayout.sourceDir(baseDir, ownerId, sourceId).resolve(kind.fileName());
    }
}
