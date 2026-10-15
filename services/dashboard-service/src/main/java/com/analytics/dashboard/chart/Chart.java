package com.analytics.dashboard.chart;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "charts")
public class Chart {

    public enum Type { BAR, LINE, AREA, PIE, KPI, SCATTER, TABLE }

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false, updatable = false, length = 64)
    private String ownerId;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(name = "data_source_id", nullable = false, updatable = false)
    private UUID dataSourceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "chart_type", nullable = false, length = 10)
    private Type type;

    /** {@link ChartConfig} as JSON. */
    @Column(nullable = false, columnDefinition = "text")
    private String config;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected Chart() {
        // for JPA
    }

    public Chart(String ownerId, UUID dataSourceId, String name, Type type, String config) {
        this.id = UUID.randomUUID();
        this.ownerId = Objects.requireNonNull(ownerId);
        this.dataSourceId = Objects.requireNonNull(dataSourceId);
        this.name = Objects.requireNonNull(name);
        this.type = Objects.requireNonNull(type);
        this.config = Objects.requireNonNull(config);
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    public void update(String name, Type type, String config) {
        this.name = Objects.requireNonNull(name);
        this.type = Objects.requireNonNull(type);
        this.config = Objects.requireNonNull(config);
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getOwnerId() { return ownerId; }
    public String getName() { return name; }
    public UUID getDataSourceId() { return dataSourceId; }
    public Type getType() { return type; }
    public String getConfig() { return config; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public long getVersion() { return version; }
}
