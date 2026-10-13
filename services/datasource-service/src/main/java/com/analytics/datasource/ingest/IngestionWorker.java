package com.analytics.datasource.ingest;

import com.analytics.datasource.config.IngestionConfig;
import com.analytics.datasource.source.DataSource;
import com.analytics.datasource.source.DataSourceRepository;
import com.analytics.datasource.source.SourceColumn;
import com.analytics.datasource.storage.FileStorage;
import com.analytics.datasource.storage.FileStorage.StoredFile;
import com.analytics.datasource.outbox.EventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.FileSystemUtils;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Converts a staged upload in the background: detect columns, write Parquet, keep or delete the
 * original as the user chose, then mark the source READY (or FAILED) and announce it.
 * The staging folder is always removed afterwards.
 */
@Component
public class IngestionWorker {

    private static final Logger log = LoggerFactory.getLogger(IngestionWorker.class);

    private final DataSourceRepository repository;
    private final ParquetConverter converter;
    private final FileStorage storage;
    private final EventPublisher events;
    private final TransactionTemplate tx;

    public IngestionWorker(DataSourceRepository repository, ParquetConverter converter, FileStorage storage,
                           EventPublisher events, TransactionTemplate tx) {
        this.repository = repository;
        this.converter = converter;
        this.storage = storage;
        this.events = events;
        this.tx = tx;
    }

    @Async(IngestionConfig.INGESTION_EXECUTOR)
    public void process(UUID sourceId, Path stagingDir, Path uploadedFile, String sheet) {
        try {
            DataSource source = repository.findById(sourceId).orElse(null);
            if (source == null) {
                return; // deleted while queued
            }
            ParquetConverter.Result result = converter.convert(uploadedFile, source.getFileFormat(), sheet,
                    stagingDir, stagingDir.resolve("data.parquet"));

            storage.put(source.getOwnerId(), sourceId, StoredFile.DATA, stagingDir.resolve("data.parquet"));
            if (source.isKeepOriginal()) {
                storage.put(source.getOwnerId(), sourceId, StoredFile.ORIGINAL, uploadedFile);
            }

            boolean stillExists = Boolean.TRUE.equals(tx.execute(status -> repository.findById(sourceId).map(current -> {
                current.markReady(result.columns(), result.rowCount());
                events.publish("DataSourceReady", sourceId, current.getOwnerId(), readyData(current, result.columns()));
                return true;
            }).orElse(false)));
            if (!stillExists) {
                storage.deleteAll(source.getOwnerId(), sourceId); // deleted by the user during conversion
                return;
            }
            log.info("Data source {} ready: {} rows, {} columns", sourceId, result.rowCount(), result.columns().size());
        } catch (IngestionException e) {
            fail(sourceId, e.getMessage());
        } catch (Exception e) {
            log.error("Unexpected error converting data source {}", sourceId, e);
            fail(sourceId, "The file could not be processed. Please try again, or contact support if it keeps failing.");
        } finally {
            FileSystemUtils.deleteRecursively(stagingDir.toFile());
        }
    }

    private void fail(UUID sourceId, String message) {
        tx.executeWithoutResult(status -> repository.findById(sourceId).ifPresent(source -> {
            source.markFailed(message);
            events.publish("DataSourceFailed", sourceId, source.getOwnerId(), Map.of("name", source.getName()));
            try {
                storage.deleteAll(source.getOwnerId(), sourceId);
            } catch (Exception cleanup) {
                log.warn("Could not clean up files of failed data source {}", sourceId, cleanup);
            }
        }));
    }

    /** Event payload describing a source's current data; shared with API refreshes. */
    public static Map<String, Object> readyData(DataSource source, List<SourceColumn> columns) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("name", source.getName());
        data.put("format", source.getFileFormat() == null ? source.getType().name() : source.getFileFormat().name());
        data.put("rowCount", source.getRowCount());
        data.put("columns", columns.stream()
                .map(c -> Map.of("name", c.getName(), "type", c.getDataType().name()))
                .toList());
        return data;
    }
}
