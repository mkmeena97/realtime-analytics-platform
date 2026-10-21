package com.analytics.datasource.hook;

import com.analytics.datasource.ingest.IngestionException;
import com.analytics.datasource.ingest.IngestionWorker;
import com.analytics.datasource.ingest.ParquetConverter;
import com.analytics.datasource.outbox.EventPublisher;
import com.analytics.datasource.source.DataSource;
import com.analytics.datasource.source.DataSourceRepository;
import com.analytics.datasource.storage.FileStorage;
import com.analytics.datasource.storage.FileStorage.StoredFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.FileSystemUtils;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Adds waiting webhook deliveries to their data sources, every couple of seconds. Deliveries that
 * arrive close together are applied together, so a burst rebuilds the data once, not once per
 * delivery. A per-source database lock makes sure only one instance works on a source at a time.
 * When the data changed, DataSourceReady (first data) or DataSourceRefreshed is announced, so open
 * dashboards update and alerts are checked, exactly as for uploads and API sources.
 */
@Component
public class PushApplier {

    private static final Logger log = LoggerFactory.getLogger(PushApplier.class);
    /** Deliveries applied in one go per source. */
    static final int BATCH = 500;
    private static final int SOURCES_PER_RUN = 20;

    private final DataSourceRepository sources;
    private final PushBatchRepository batches;
    private final ParquetConverter converter;
    private final FileStorage storage;
    private final EventPublisher events;
    private final TransactionTemplate tx;
    private final WebhookProperties properties;
    private final Path stagingRoot;

    public PushApplier(DataSourceRepository sources, PushBatchRepository batches, ParquetConverter converter,
                       FileStorage storage, EventPublisher events, TransactionTemplate tx, WebhookProperties properties,
                       @Value("${app.storage.staging-dir}") String stagingDir) {
        this.sources = sources;
        this.batches = batches;
        this.converter = converter;
        this.storage = storage;
        this.events = events;
        this.tx = tx;
        this.properties = properties;
        this.stagingRoot = Path.of(stagingDir).toAbsolutePath().normalize();
    }

    @Scheduled(initialDelayString = "${app.webhooks.apply-interval-ms}", fixedDelayString = "${app.webhooks.apply-interval-ms}")
    public void run() {
        if (!properties.applierEnabled()) {
            return;
        }
        applyWaiting();
    }

    /** Applies what is waiting now; returns how many sources were updated. */
    public int applyWaiting() {
        int updated = 0;
        for (UUID id : batches.sourcesWithBatches(SOURCES_PER_RUN)) {
            try {
                if (apply(id)) {
                    updated++;
                }
            } catch (RuntimeException e) {
                log.error("Could not apply webhook deliveries for source {}; will retry", id, e);
            }
        }
        return updated;
    }

    /** Applies one source's waiting deliveries; false when another instance is already doing it. */
    boolean apply(UUID sourceId) {
        Boolean done = tx.execute(status -> {
            if (!batches.tryLock(sourceId)) {
                return false;
            }
            DataSource source = sources.findById(sourceId).orElse(null);
            List<PushBatch> waiting = batches.findBySourceIdOrderByIdAsc(sourceId, Limit.of(BATCH));
            if (source == null || waiting.isEmpty()) {
                return false;
            }
            Instant now = Instant.now();
            Path workDir = stagingRoot.resolve("push-" + sourceId + "-" + UUID.randomUUID());
            try {
                Files.createDirectories(workDir);
                // REPLACE keeps only the latest delivery; APPEND adds every one, oldest first.
                boolean replace = source.getPushMode() == DataSource.PushMode.REPLACE;
                List<PushBatch> used = replace ? List.of(waiting.getLast()) : waiting;
                Path records = workDir.resolve("records.json");
                writeArray(used, records);

                Path existing = null;
                Path current = storage.localPath(source.getOwnerId(), sourceId, StoredFile.DATA);
                if (!replace && source.getStatus() == DataSource.Status.READY && Files.isRegularFile(current)) {
                    existing = workDir.resolve("current.parquet");
                    Files.copy(current, existing, StandardCopyOption.REPLACE_EXISTING);
                }
                Path output = workDir.resolve("data.parquet");
                ParquetConverter.Result result = converter.append(existing, records, workDir, output);
                storage.put(source.getOwnerId(), sourceId, StoredFile.DATA, output);

                boolean wasReady = source.getStatus() == DataSource.Status.READY;
                source.pushApplied(result.columns(), result.rowCount(), now);
                events.publish(wasReady ? "DataSourceRefreshed" : "DataSourceReady", sourceId, source.getOwnerId(),
                        IngestionWorker.readyData(source, result.columns()));
            } catch (IngestionException e) {
                // These deliveries can never be added (e.g. a field changed its kind of value).
                // Drop them so later ones are not stuck behind them, and show why.
                log.info("Webhook deliveries for source {} could not be added: {}", sourceId, e.getMessage());
                source.pushFailed(e.getMessage(), now);
                events.publish("DataSourceRefreshFailed", sourceId, source.getOwnerId(),
                        java.util.Map.of("name", source.getName()));
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            } finally {
                FileSystemUtils.deleteRecursively(workDir.toFile());
            }
            batches.deleteAllInBatch(waiting);
            return true;
        });
        return Boolean.TRUE.equals(done);
    }

    /** Joins the deliveries' record arrays into one JSON array, without parsing them again. */
    private static void writeArray(List<PushBatch> used, Path file) throws IOException {
        try (OutputStream out = Files.newOutputStream(file)) {
            out.write('[');
            for (int i = 0; i < used.size(); i++) {
                String payload = used.get(i).getPayload().strip();
                String inner = payload.substring(1, payload.length() - 1).strip(); // payloads are non-empty arrays
                if (i > 0) {
                    out.write(',');
                }
                out.write(inner.getBytes(StandardCharsets.UTF_8));
            }
            out.write(']');
        }
    }
}
