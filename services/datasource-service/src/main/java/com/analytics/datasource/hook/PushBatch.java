package com.analytics.datasource.hook;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** One webhook delivery, waiting to be added to its data source. */
@Entity
@Table(name = "push_batches")
public class PushBatch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "source_id", nullable = false, updatable = false)
    private UUID sourceId;

    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt;

    @Column(name = "record_count", nullable = false, updatable = false)
    private int recordCount;

    /** JSON array of the records. */
    @Column(nullable = false, updatable = false, columnDefinition = "text")
    private String payload;

    protected PushBatch() {
    }

    public PushBatch(UUID sourceId, Instant receivedAt, int recordCount, String payload) {
        this.sourceId = sourceId;
        this.receivedAt = receivedAt;
        this.recordCount = recordCount;
        this.payload = payload;
    }

    public Long getId() { return id; }
    public UUID getSourceId() { return sourceId; }
    public Instant getReceivedAt() { return receivedAt; }
    public int getRecordCount() { return recordCount; }
    public String getPayload() { return payload; }
}
