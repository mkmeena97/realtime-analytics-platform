package com.analytics.alert.rule;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Watch one number from a data source and say when it crosses a limit. */
@Entity
@Table(name = "alert_rules")
public class AlertRule {

    public enum Aggregation { COUNT, COUNT_DISTINCT, SUM, AVG, MIN, MAX }

    public enum Condition { ABOVE, BELOW, EQUALS, INCREASES_BY, DECREASES_BY }

    /** UNKNOWN until the first check; TRIGGERED while the condition holds. */
    public enum State { UNKNOWN, OK, TRIGGERED }

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false, updatable = false, length = 64)
    private String ownerId;

    @Column(name = "owner_email", length = 320)
    private String ownerEmail;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(name = "data_source_id", nullable = false, updatable = false)
    private UUID dataSourceId;

    @Column(name = "data_source_name", nullable = false, length = 200)
    private String dataSourceName;

    @Column(name = "measure_column", length = 255)
    private String measureColumn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Aggregation aggregation;

    /** Chart-style filters as JSON. */
    @Column(nullable = false, columnDefinition = "text")
    private String filters;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Condition condition;

    @Column(nullable = false)
    private double threshold;

    @Column(name = "cooldown_minutes", nullable = false)
    private int cooldownMinutes;

    @Column(name = "notify_email", nullable = false)
    private boolean notifyEmail;

    @Column(nullable = false)
    private boolean enabled;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private State state;

    @Column(name = "last_value")
    private Double lastValue;

    @Column(name = "last_checked_at")
    private Instant lastCheckedAt;

    @Column(name = "last_triggered_at")
    private Instant lastTriggeredAt;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected AlertRule() {
        // for JPA
    }

    public AlertRule(String ownerId, String ownerEmail, UUID dataSourceId) {
        this.id = UUID.randomUUID();
        this.ownerId = Objects.requireNonNull(ownerId);
        this.ownerEmail = ownerEmail;
        this.dataSourceId = Objects.requireNonNull(dataSourceId);
        this.state = State.UNKNOWN;
        this.createdAt = Instant.now();
        this.updatedAt = createdAt;
    }

    /** Changing what is watched or the limit starts over: the next check decides the state afresh. */
    public void define(String name, String dataSourceName, String measureColumn, Aggregation aggregation, String filtersJson,
                       Condition condition, double threshold, int cooldownMinutes, boolean notifyEmail, boolean enabled) {
        boolean sameMetric = Objects.equals(this.measureColumn, measureColumn) && this.aggregation == aggregation
                && Objects.equals(this.filters, filtersJson);
        this.name = name;
        this.dataSourceName = dataSourceName;
        this.measureColumn = measureColumn;
        this.aggregation = aggregation;
        this.filters = filtersJson;
        this.condition = condition;
        this.threshold = threshold;
        this.cooldownMinutes = cooldownMinutes;
        this.notifyEmail = notifyEmail;
        this.enabled = enabled;
        if (!sameMetric) {
            this.lastValue = null;
        }
        this.state = State.UNKNOWN;
        this.updatedAt = Instant.now();
    }

    /** Records a check. Returns true when the user should be told now. */
    public boolean checked(double value, boolean conditionMet, Instant now) {
        boolean notify = conditionMet && (state != State.TRIGGERED || cooledDown(now));
        this.lastValue = value;
        this.lastCheckedAt = now;
        this.lastError = null;
        this.state = conditionMet ? State.TRIGGERED : State.OK;
        if (notify) {
            this.lastTriggeredAt = now;
        }
        return notify;
    }

    public void checkFailed(String message, Instant now) {
        this.lastCheckedAt = now;
        this.lastError = message.length() > 500 ? message.substring(0, 500) : message;
    }

    private boolean cooledDown(Instant now) {
        return lastTriggeredAt == null || !now.isBefore(lastTriggeredAt.plus(Duration.ofMinutes(cooldownMinutes)));
    }

    public void ownerEmail(String email) {
        if (email != null && !email.isBlank()) {
            this.ownerEmail = email;
        }
    }

    public UUID getId() { return id; }
    public String getOwnerId() { return ownerId; }
    public String getOwnerEmail() { return ownerEmail; }
    public String getName() { return name; }
    public UUID getDataSourceId() { return dataSourceId; }
    public String getDataSourceName() { return dataSourceName; }
    public String getMeasureColumn() { return measureColumn; }
    public Aggregation getAggregation() { return aggregation; }
    public String getFilters() { return filters; }
    public Condition getCondition() { return condition; }
    public double getThreshold() { return threshold; }
    public int getCooldownMinutes() { return cooldownMinutes; }
    public boolean isNotifyEmail() { return notifyEmail; }
    public boolean isEnabled() { return enabled; }
    public State getState() { return state; }
    public Double getLastValue() { return lastValue; }
    public Instant getLastCheckedAt() { return lastCheckedAt; }
    public Instant getLastTriggeredAt() { return lastTriggeredAt; }
    public String getLastError() { return lastError; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public long getVersion() { return version; }
}
