package com.analytics.alert.history;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** A rule's number at one check, for its trend chart. */
@Entity
@Table(name = "alert_metric_points")
public class MetricPoint {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "rule_id", nullable = false, updatable = false)
    private UUID ruleId;

    @Column(name = "checked_at", nullable = false, updatable = false)
    private Instant checkedAt;

    @Column(nullable = false, updatable = false)
    private double value;

    protected MetricPoint() {
        // for JPA
    }

    public MetricPoint(UUID ruleId, Instant checkedAt, double value) {
        this.ruleId = ruleId;
        this.checkedAt = checkedAt;
        this.value = value;
    }

    public Instant getCheckedAt() { return checkedAt; }
    public double getValue() { return value; }
}
