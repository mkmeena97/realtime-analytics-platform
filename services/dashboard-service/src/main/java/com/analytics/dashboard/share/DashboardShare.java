package com.analytics.dashboard.share;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/** One dashboard shared with one user, view only. */
@Entity
@Table(name = "dashboard_shares")
public class DashboardShare {

    @Embeddable
    public record Key(@Column(name = "dashboard_id") UUID dashboardId,
                      @Column(name = "recipient_id", length = 64) String recipientId) implements Serializable {
    }

    @EmbeddedId
    private Key id;

    @Column(name = "recipient_email", nullable = false, length = 320)
    private String recipientEmail;

    @Column(name = "recipient_name", length = 200)
    private String recipientName;

    @Column(name = "shared_by_name", length = 200)
    private String sharedByName;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected DashboardShare() {
        // for JPA
    }

    public DashboardShare(UUID dashboardId, String recipientId, String recipientEmail, String recipientName,
                          String sharedByName) {
        this.id = new Key(dashboardId, recipientId);
        this.recipientEmail = recipientEmail;
        this.recipientName = truncate(recipientName);
        this.sharedByName = truncate(sharedByName);
        this.createdAt = Instant.now();
    }

    private static String truncate(String value) {
        return value == null || value.length() <= 200 ? value : value.substring(0, 200);
    }

    public UUID getDashboardId() { return id.dashboardId(); }
    public String getRecipientId() { return id.recipientId(); }
    public String getRecipientEmail() { return recipientEmail; }
    public String getRecipientName() { return recipientName; }
    public String getSharedByName() { return sharedByName; }
    public Instant getCreatedAt() { return createdAt; }
}
