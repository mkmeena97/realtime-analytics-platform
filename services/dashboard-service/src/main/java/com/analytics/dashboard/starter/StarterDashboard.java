package com.analytics.dashboard.starter;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/** Records that a data source's overview dashboard was created (whether or not it still exists). */
@Entity
@Table(name = "starter_dashboards")
public class StarterDashboard {

    @Embeddable
    public record Key(@Column(name = "owner_id", length = 64) String ownerId,
                      @Column(name = "data_source_id") UUID dataSourceId) implements Serializable {
    }

    @EmbeddedId
    private Key id;

    @Column(name = "dashboard_id")
    private UUID dashboardId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected StarterDashboard() {
        // for JPA
    }

    public StarterDashboard(String ownerId, UUID dataSourceId, UUID dashboardId) {
        this.id = new Key(ownerId, dataSourceId);
        this.dashboardId = dashboardId;
        this.createdAt = Instant.now();
    }

    public UUID getDataSourceId() { return id.dataSourceId(); }
    public String getOwnerId() { return id.ownerId(); }
    public UUID getDashboardId() { return dashboardId; }
}
