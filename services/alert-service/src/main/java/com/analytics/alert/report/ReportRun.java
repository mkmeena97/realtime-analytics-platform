package com.analytics.alert.report;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** One send of a report. */
@Entity
@Table(name = "report_runs")
public class ReportRun {

    @Id
    private UUID id;

    @Column(name = "schedule_id", nullable = false, updatable = false)
    private UUID scheduleId;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "finished_at", nullable = false)
    private Instant finishedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private ReportSchedule.Status status;

    @Column(nullable = false)
    private boolean manual;

    @Column(name = "recipient_count", nullable = false)
    private int recipientCount;

    @Column(name = "chart_count", nullable = false)
    private int chartCount;

    @Column(length = 500)
    private String error;

    protected ReportRun() {
    }

    public ReportRun(UUID scheduleId, Instant startedAt, Instant finishedAt, ReportSchedule.Status status, boolean manual,
                     int recipientCount, int chartCount, String error) {
        this.id = UUID.randomUUID();
        this.scheduleId = scheduleId;
        this.startedAt = startedAt;
        this.finishedAt = finishedAt;
        this.status = status;
        this.manual = manual;
        this.recipientCount = recipientCount;
        this.chartCount = chartCount;
        this.error = error == null ? null : error.length() > 500 ? error.substring(0, 500) : error;
    }

    public UUID getId() { return id; }
    public UUID getScheduleId() { return scheduleId; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getFinishedAt() { return finishedAt; }
    public ReportSchedule.Status getStatus() { return status; }
    public boolean isManual() { return manual; }
    public int getRecipientCount() { return recipientCount; }
    public int getChartCount() { return chartCount; }
    public String getError() { return error; }
}
