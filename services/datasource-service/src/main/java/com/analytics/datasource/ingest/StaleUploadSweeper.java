package com.analytics.datasource.ingest;

import com.analytics.datasource.source.DataSource;
import com.analytics.datasource.source.DataSourceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.FileSystemUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.stream.Stream;

/**
 * Housekeeping for uploads that never finished, for example because the service was restarted
 * mid-conversion: such sources are marked FAILED so the user sees what happened, and leftover
 * staging folders are removed. Only old items are touched, so other instances' work is safe.
 */
@Component
public class StaleUploadSweeper {

    private static final Logger log = LoggerFactory.getLogger(StaleUploadSweeper.class);

    private final DataSourceRepository repository;
    private final Path stagingRoot;
    private final Duration maxAge;

    public StaleUploadSweeper(DataSourceRepository repository,
                              @Value("${app.storage.staging-dir}") String stagingDir,
                              @Value("${app.ingest.stale-after:PT30M}") Duration maxAge) {
        this.repository = repository;
        this.stagingRoot = Path.of(stagingDir).toAbsolutePath().normalize();
        this.maxAge = maxAge;
    }

    @Scheduled(initialDelayString = "PT1M", fixedDelayString = "PT5M")
    @Transactional
    public void sweep() {
        Instant cutoff = Instant.now().minus(maxAge);
        for (DataSource source : repository.findAllByTypeAndStatusAndUpdatedAtBefore(DataSource.Type.FILE, DataSource.Status.PENDING, cutoff)) {
            source.markFailed("Processing was interrupted. Please upload the file again.");
            log.warn("Marked stale upload {} as failed", source.getId());
        }
        if (Files.isDirectory(stagingRoot)) {
            try (Stream<Path> dirs = Files.list(stagingRoot)) {
                dirs.filter(dir -> isOlderThan(dir, cutoff))
                        .forEach(dir -> FileSystemUtils.deleteRecursively(dir.toFile()));
            } catch (IOException e) {
                log.warn("Could not clean the staging folder", e);
            }
        }
    }

    private static boolean isOlderThan(Path path, Instant cutoff) {
        try {
            return Files.getLastModifiedTime(path).toInstant().isBefore(cutoff);
        } catch (IOException e) {
            return false;
        }
    }
}
