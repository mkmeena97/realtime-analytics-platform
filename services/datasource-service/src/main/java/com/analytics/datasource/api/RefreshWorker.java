package com.analytics.datasource.api;

import com.analytics.datasource.ingest.IngestionException;
import com.analytics.datasource.ingest.IngestionWorker;
import com.analytics.datasource.outbox.EventPublisher;
import com.analytics.datasource.source.DataSource;
import com.analytics.datasource.source.DataSourceRepository;
import com.analytics.datasource.storage.FileStorage;
import com.analytics.datasource.storage.FileStorage.StoredFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.FileSystemUtils;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Fetches one API source: call the API, store the new data if it changed, and record the outcome.
 * The first successful fetch announces DataSourceReady; later changes announce DataSourceRefreshed.
 * Unchanged data (same ETag or same records) is not stored or announced again.
 */
@Component
public class RefreshWorker {

    private static final Logger log = LoggerFactory.getLogger(RefreshWorker.class);
    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final DataSourceRepository repository;
    private final ApiLoader loader;
    private final SecretBox secrets;
    private final FileStorage storage;
    private final EventPublisher events;
    private final TransactionTemplate tx;
    private final Path stagingRoot;

    public RefreshWorker(DataSourceRepository repository, ApiLoader loader, SecretBox secrets, FileStorage storage,
                         EventPublisher events, TransactionTemplate tx,
                         @Value("${app.storage.staging-dir}") String stagingDir) {
        this.repository = repository;
        this.loader = loader;
        this.secrets = secrets;
        this.storage = storage;
        this.events = events;
        this.tx = tx;
        this.stagingRoot = Path.of(stagingDir).toAbsolutePath().normalize();
    }

    public void refresh(UUID sourceId) {
        DataSource source = repository.findById(sourceId).orElse(null);
        if (source == null || source.getType() != DataSource.Type.API) {
            return;
        }
        String configJson = source.getApiConfig();
        Path workDir = stagingRoot.resolve("api-refresh-" + sourceId + "-" + UUID.randomUUID());
        try {
            Files.createDirectories(workDir);
            ApiConfig config = MAPPER.readValue(configJson, ApiConfig.class);
            String secret = source.getApiSecret() == null ? null : secrets.decrypt(source.getApiSecret(), sourceId);
            if (config.needsSecret() && secret == null) {
                throw new IngestionException("The API credentials are missing. Edit the connection and enter them again.");
            }

            // Start from scratch if nothing was loaded yet, or the stored data went missing.
            boolean hasData = source.getStatus() == DataSource.Status.READY
                    && Files.isRegularFile(storage.localPath(source.getOwnerId(), sourceId, StoredFile.DATA));
            // An empty records path means "find the records"; the path found is remembered.
            boolean findPath = config.recordsPath().isEmpty();
            ApiLoader.Loaded loaded = loader.load(config, secret, hasData ? source.getEtag() : null,
                    hasData ? source.getContentHash() : null, findPath, 0, workDir);

            if (!loaded.unchanged()) {
                storage.put(source.getOwnerId(), sourceId, StoredFile.DATA, loaded.parquet());
            }
            tx.executeWithoutResult(status -> repository.findById(sourceId).ifPresentOrElse(current -> {
                if (!Objects.equals(configJson, current.getApiConfig())) {
                    return; // edited meanwhile; the edit already asked for a new fetch
                }
                if (findPath && !loaded.recordsPath().isEmpty()) {
                    current.rememberApiConfig(MAPPER.writeValueAsString(config.withRecordsPath(loaded.recordsPath())));
                }
                boolean changed = !loaded.unchanged();
                if (changed) {
                    boolean wasReady = current.getStatus() == DataSource.Status.READY;
                    current.markReady(loaded.result().columns(), loaded.result().rowCount());
                    events.publish(wasReady ? "DataSourceRefreshed" : "DataSourceReady", sourceId, current.getOwnerId(),
                            IngestionWorker.readyData(current, loaded.result().columns()));
                }
                current.refreshSucceeded(changed, loaded.hash(), loaded.etag(), Instant.now());
            }, () -> deleteFiles(source)));
            log.debug("Refreshed API source {}: {}", sourceId, loaded.unchanged() ? "unchanged" : "changed");
        } catch (IngestionException e) {
            failed(sourceId, configJson, e.getMessage());
        } catch (OptimisticLockingFailureException e) {
            log.info("API source {} changed during refresh; it will be fetched again", sourceId);
        } catch (Exception e) {
            log.error("Unexpected error refreshing API source {}", sourceId, e);
            failed(sourceId, configJson, "The API data could not be processed. It will be retried automatically.");
        } finally {
            FileSystemUtils.deleteRecursively(workDir.toFile());
        }
    }

    private void failed(UUID sourceId, String configJson, String message) {
        try {
            tx.executeWithoutResult(status -> repository.findById(sourceId).ifPresent(current -> {
                if (Objects.equals(configJson, current.getApiConfig())) {
                    boolean wasReady = current.getStatus() == DataSource.Status.READY;
                    current.refreshFailed(message, Instant.now());
                    events.publish(wasReady ? "DataSourceRefreshFailed" : "DataSourceFailed", sourceId,
                            current.getOwnerId(), Map.of("name", current.getName()));
                }
            }));
        } catch (OptimisticLockingFailureException e) {
            log.info("API source {} changed while recording a failed refresh", sourceId);
        }
    }

    private void deleteFiles(DataSource source) {
        try {
            storage.deleteAll(source.getOwnerId(), source.getId()); // deleted by the user during the fetch
        } catch (Exception e) {
            log.warn("Could not remove files of deleted API source {}", source.getId(), e);
        }
    }
}
