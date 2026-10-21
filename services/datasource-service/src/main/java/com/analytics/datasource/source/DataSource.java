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

    public enum Type { FILE, API, PUSH }

    /** PUSH sources: add each delivery to the data, or replace the data with the latest delivery. */
    public enum PushMode { APPEND, REPLACE }

    public enum Status { PENDING, READY, FAILED }

    public enum FileFormat { CSV, EXCEL, JSON, DOCX, MARKDOWN, TEXT }

    public enum RefreshStatus { CHANGED, UNCHANGED, FAILED }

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

    /** API sources: connection settings as JSON (never secrets). */
    @Column(name = "api_config")
    private String apiConfig;

    /** API sources: the credential, AES-GCM encrypted. Never returned by the API. */
    @Column(name = "api_secret")
    private String apiSecret;

    @Column(name = "refresh_interval_seconds")
    private Integer refreshIntervalSeconds;

    @Column(name = "next_refresh_at")
    private Instant nextRefreshAt;

    @Column(name = "last_refresh_at")
    private Instant lastRefreshAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "last_refresh_status", length = 10)
    private RefreshStatus lastRefreshStatus;

    @Column(name = "last_refresh_error", length = 500)
    private String lastRefreshError;

    @Column(name = "last_changed_at")
    private Instant lastChangedAt;

    @Column(name = "content_hash", length = 64)
    private String contentHash;

    @Column(length = 200)
    private String etag;

    @Column(name = "consecutive_failures", nullable = false)
    private int consecutiveFailures;

    /** Webhook token, SHA-256 hashed; null when the source has no webhook. */
    @Column(name = "hook_token_hash", length = 64)
    private String hookTokenHash;

    @Column(name = "hook_token_hint", length = 8)
    private String hookTokenHint;

    @Enumerated(EnumType.STRING)
    @Column(name = "push_mode", length = 10)
    private PushMode pushMode;

    @Column(name = "last_push_at")
    private Instant lastPushAt;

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

    /** A new API source; its first fetch is due right away. */
    public static DataSource apiSource(String ownerId, String name, String apiConfigJson, int refreshIntervalSeconds) {
        DataSource source = new DataSource(ownerId, name, Type.API);
        source.apiConfig = Objects.requireNonNull(apiConfigJson);
        source.refreshIntervalSeconds = refreshIntervalSeconds;
        source.nextRefreshAt = source.createdAt;
        return source;
    }

    /** A new source that receives its data by webhook; it waits for the first delivery. */
    public static DataSource pushSource(String ownerId, String name, PushMode mode) {
        DataSource source = new DataSource(ownerId, name, Type.PUSH);
        source.pushMode = Objects.requireNonNull(mode);
        return source;
    }

    public void setHookToken(String hash, String hint) {
        this.hookTokenHash = hash;
        this.hookTokenHint = hint;
        touch();
    }

    /**
     * Deliveries were added to the data: the caller has stored the new data file and passes its
     * columns and row count.
     */
    public void pushApplied(List<SourceColumn> detectedColumns, long rows, Instant now) {
        markReady(detectedColumns, rows);
        this.lastPushAt = now;
        this.lastChangedAt = now;
        this.lastRefreshAt = now;
        this.lastRefreshStatus = RefreshStatus.CHANGED;
        this.lastRefreshError = null;
    }

    /** Deliveries could not be added; the data stays as it was and the reason is shown. */
    public void pushFailed(String message, Instant now) {
        String shortMessage = message.length() > 500 ? message.substring(0, 500) : message;
        this.lastPushAt = now;
        this.lastRefreshAt = now;
        this.lastRefreshStatus = RefreshStatus.FAILED;
        this.lastRefreshError = shortMessage;
        touch();
    }

    /** New connection settings: the next fetch starts from scratch and is due right away. */
    public void updateApiConnection(String name, String apiConfigJson, int refreshIntervalSeconds) {
        this.name = Objects.requireNonNull(name);
        this.apiConfig = Objects.requireNonNull(apiConfigJson);
        this.refreshIntervalSeconds = refreshIntervalSeconds;
        this.etag = null;
        this.contentHash = null;
        this.consecutiveFailures = 0;
        requestRefresh();
    }

    /** Stores the records path found automatically, without fetching again. */
    public void rememberApiConfig(String apiConfigJson) {
        this.apiConfig = Objects.requireNonNull(apiConfigJson);
        touch();
    }

    public void setApiSecret(String encrypted) {
        this.apiSecret = encrypted;
        touch();
    }

    public void requestRefresh() {
        this.nextRefreshAt = Instant.now();
        touch();
    }

    /**
     * A successful fetch. {@code changed} means new data was stored; the caller has already
     * replaced the data file and passes the new columns and row count.
     */
    public void refreshSucceeded(boolean changed, String hash, String newEtag, Instant now) {
        this.lastRefreshAt = now;
        this.lastRefreshStatus = changed ? RefreshStatus.CHANGED : RefreshStatus.UNCHANGED;
        this.lastRefreshError = null;
        this.consecutiveFailures = 0;
        if (changed) {
            this.lastChangedAt = now;
            this.contentHash = hash;
        }
        if (newEtag != null) {
            this.etag = newEtag.length() > 200 ? null : newEtag;
        }
        this.nextRefreshAt = now.plusSeconds(refreshIntervalSeconds);
        touch();
    }

    /**
     * A failed fetch. A source that never loaded becomes FAILED; a READY source keeps its last good
     * data and shows the error. Retries back off: the interval doubles per failure, up to an hour
     * (or the interval itself, if that is longer).
     */
    public void refreshFailed(String message, Instant now) {
        String shortMessage = message.length() > 500 ? message.substring(0, 500) : message;
        this.lastRefreshAt = now;
        this.lastRefreshStatus = RefreshStatus.FAILED;
        this.lastRefreshError = shortMessage;
        this.consecutiveFailures++;
        if (status != Status.READY) {
            this.status = Status.FAILED;
            this.errorMessage = shortMessage;
        }
        long base = refreshIntervalSeconds;
        long cap = Math.max(base, 3600);
        long delay = Math.min(cap, base << Math.min(consecutiveFailures, 20));
        this.nextRefreshAt = now.plusSeconds(delay);
        touch();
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
    public String getHookTokenHash() { return hookTokenHash; }
    public String getHookTokenHint() { return hookTokenHint; }
    public PushMode getPushMode() { return pushMode; }
    public Instant getLastPushAt() { return lastPushAt; }
    public String getErrorMessage() { return errorMessage; }
    public List<SourceColumn> getColumns() { return List.copyOf(columns); }
    public String getApiConfig() { return apiConfig; }
    public String getApiSecret() { return apiSecret; }
    public Integer getRefreshIntervalSeconds() { return refreshIntervalSeconds; }
    public Instant getNextRefreshAt() { return nextRefreshAt; }
    public Instant getLastRefreshAt() { return lastRefreshAt; }
    public RefreshStatus getLastRefreshStatus() { return lastRefreshStatus; }
    public String getLastRefreshError() { return lastRefreshError; }
    public Instant getLastChangedAt() { return lastChangedAt; }
    public String getContentHash() { return contentHash; }
    public String getEtag() { return etag; }
    public int getConsecutiveFailures() { return consecutiveFailures; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
