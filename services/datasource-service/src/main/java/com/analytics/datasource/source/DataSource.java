package com.analytics.datasource.source;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "data_sources")
public class DataSource {

    public enum Type { FILE, API }

    public enum Status { PENDING, READY, FAILED }

    public enum FileFormat { CSV, EXCEL, JSON }

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false, updatable = false, length = 64)
    private String ownerId;

    @Column(nullable = false, length = 200)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 10)
    private Type type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;

    @Enumerated(EnumType.STRING)
    @Column(name = "file_format", updatable = false, length = 10)
    private FileFormat fileFormat;

    @Column(name = "original_filename", updatable = false, length = 255)
    private String originalFilename;

    @Column(name = "size_bytes", updatable = false)
    private Long sizeBytes;

    @Column(name = "row_count")
    private Long rowCount;

    /** The user's choice: keep the uploaded file after conversion. While READY, the file exists exactly when this is true. */
    @Column(name = "keep_original", nullable = false)
    private boolean keepOriginal;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

    @ElementCollection
    @CollectionTable(name = "data_source_columns", joinColumns = @JoinColumn(name = "data_source_id"))
    @OrderColumn(name = "position")
    private List<SourceColumn> columns = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected DataSource() {
        // for JPA
    }

    public DataSource(String ownerId, String name, Type type) {
        this.id = UUID.randomUUID();
        this.ownerId = Objects.requireNonNull(ownerId);
        this.name = Objects.requireNonNull(name);
        this.type = Objects.requireNonNull(type);
        this.status = Status.PENDING;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    public static DataSource uploadedFile(String ownerId, String name, FileFormat format, String originalFilename,
                                          long sizeBytes, boolean keepOriginal) {
        DataSource source = new DataSource(ownerId, name, Type.FILE);
        source.fileFormat = Objects.requireNonNull(format);
        source.originalFilename = originalFilename;
        source.sizeBytes = sizeBytes;
        source.keepOriginal = keepOriginal;
        return source;
    }

    public void markReady(List<SourceColumn> detectedColumns, long rows) {
        this.columns.clear();
        this.columns.addAll(detectedColumns);
        this.rowCount = rows;
        this.status = Status.READY;
        this.errorMessage = null;
        touch();
    }

    public void markFailed(String message) {
        this.status = Status.FAILED;
        this.errorMessage = message.length() > 500 ? message.substring(0, 500) : message;
        this.keepOriginal = false; // nothing is kept for a failed upload
        touch();
    }

    public void originalDiscarded() {
        this.keepOriginal = false;
        touch();
    }

    public boolean isOriginalAvailable() {
        return status == Status.READY && keepOriginal;
    }

    private void touch() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getOwnerId() { return ownerId; }
    public String getName() { return name; }
    public Type getType() { return type; }
    public Status getStatus() { return status; }
    public FileFormat getFileFormat() { return fileFormat; }
    public String getOriginalFilename() { return originalFilename; }
    public Long getSizeBytes() { return sizeBytes; }
    public Long getRowCount() { return rowCount; }
    public boolean isKeepOriginal() { return keepOriginal; }
    public String getErrorMessage() { return errorMessage; }
    public List<SourceColumn> getColumns() { return List.copyOf(columns); }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
