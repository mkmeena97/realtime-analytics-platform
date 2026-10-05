package com.analytics.datasource.source;

import com.analytics.common.web.NotFoundException;
import com.analytics.datasource.ingest.IngestionException;
import com.analytics.datasource.ingest.IngestionWorker;
import com.analytics.datasource.ingest.UploadInspector;
import com.analytics.datasource.outbox.EventPublisher;
import com.analytics.datasource.storage.FileStorage;
import com.analytics.datasource.storage.FileStorage.StoredFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.FileSystemUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class DataSourceService {

    private static final Logger log = LoggerFactory.getLogger(DataSourceService.class);

    private final DataSourceRepository repository;
    private final FileStorage storage;
    private final IngestionWorker worker;
    private final EventPublisher events;
    private final TransactionTemplate tx;
    private final Path stagingRoot;

    public DataSourceService(DataSourceRepository repository, FileStorage storage, IngestionWorker worker,
                             EventPublisher events, TransactionTemplate tx,
                             @Value("${app.storage.staging-dir}") String stagingDir) throws IOException {
        this.repository = repository;
        this.storage = storage;
        this.worker = worker;
        this.events = events;
        this.tx = tx;
        this.stagingRoot = Path.of(stagingDir).toAbsolutePath().normalize();
        Files.createDirectories(stagingRoot);
    }

    /**
     * Validates and stages an upload, records it as PENDING and queues the conversion.
     * Returns immediately; the source becomes READY or FAILED when the conversion finishes.
     */
    public DataSource upload(String ownerId, MultipartFile file, String requestedName, boolean keepOriginal, String sheet)
            throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IngestionException("Choose a file to upload.");
        }
        String filename = UploadInspector.cleanFilename(file.getOriginalFilename());
        DataSource.FileFormat format = UploadInspector.formatFromName(filename);
        String name = (requestedName == null || requestedName.isBlank()) ? UploadInspector.baseName(filename) : requestedName.strip();
        if (name.length() > 200) {
            throw new IngestionException("The name can be at most 200 characters.");
        }

        DataSource source = DataSource.uploadedFile(ownerId, name, format, filename, file.getSize(), keepOriginal);
        Path stagingDir = Files.createDirectories(stagingRoot.resolve(source.getId().toString()));
        Path staged = stagingDir.resolve("upload." + UploadInspector.extension(filename));
        try {
            file.transferTo(staged);
            UploadInspector.verifyContent(staged, filename);
            tx.executeWithoutResult(status -> repository.save(source));
        } catch (IOException | RuntimeException e) {
            FileSystemUtils.deleteRecursively(stagingDir.toFile());
            throw e;
        }

        try {
            worker.process(source.getId(), stagingDir, staged, sheet);
        } catch (TaskRejectedException e) {
            log.warn("Ingestion queue full, rejecting upload {}", source.getId());
            FileSystemUtils.deleteRecursively(stagingDir.toFile());
            tx.executeWithoutResult(status -> repository.findById(source.getId()).ifPresent(repository::delete));
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Too many uploads are being processed right now. Please try again in a minute.");
        }
        return source;
    }

    @Transactional(readOnly = true)
    public List<DataSource> list(String ownerId) {
        return repository.findAllByOwnerIdOrderByCreatedAtDesc(ownerId);
    }

    @Transactional(readOnly = true)
    public DataSource getWithColumns(String ownerId, UUID id) {
        DataSource source = owned(ownerId, id);
        source.getColumns(); // load inside the transaction
        return source;
    }

    /** Opens the kept original file, or 404 if the user chose not to keep it or discarded it. */
    @Transactional(readOnly = true)
    public Download openOriginal(String ownerId, UUID id) throws IOException {
        DataSource source = owned(ownerId, id);
        if (!source.isOriginalAvailable()) {
            throw new NotFoundException("The original file is not kept for this data source.");
        }
        Optional<InputStream> stream = storage.open(ownerId, id, StoredFile.ORIGINAL);
        return new Download(source.getOriginalFilename(), stream.orElseThrow(
                () -> new NotFoundException("The original file is not kept for this data source.")));
    }

    /** Permanently deletes the kept original. The converted data stays. */
    @Transactional
    public DataSource discardOriginal(String ownerId, UUID id) throws IOException {
        DataSource source = owned(ownerId, id);
        if (source.isOriginalAvailable()) {
            storage.delete(ownerId, id, StoredFile.ORIGINAL);
            source.originalDiscarded();
            events.publish("DataSourceOriginalDiscarded", id, ownerId, Map.of());
        }
        return source;
    }

    @Transactional
    public void delete(String ownerId, UUID id) throws IOException {
        DataSource source = owned(ownerId, id);
        repository.delete(source);
        events.publish("DataSourceDeleted", id, ownerId, Map.of("name", source.getName()));
        storage.deleteAll(ownerId, id);
    }

    private DataSource owned(String ownerId, UUID id) {
        return repository.findByIdAndOwnerId(id, ownerId)
                .orElseThrow(() -> new NotFoundException("Data source not found."));
    }

    public record Download(String filename, InputStream content) {
    }
}
