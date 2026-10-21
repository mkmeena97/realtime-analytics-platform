package com.analytics.alert.report;

import com.analytics.alert.report.Schedule.Frequency;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.UUID;

/** A dashboard emailed to a list of people on a schedule. */
@Entity
@Table(name = "report_schedules")
public class ReportSchedule {

    public enum Status { SENT, PARTIAL, FAILED }

    /** Failed sends are tried again after 5, then 10 minutes; then the report waits for its next time. */
    static final int MAX_ATTEMPTS = 3;

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false, updatable = false, length = 64)
    private String ownerId;

    @Column(name = "owner_name", length = 200)
    private String ownerName;

    @Column(name = "dashboard_id", nullable = false)
    private UUID dashboardId;

    @Column(name = "dashboard_name", nullable = false, length = 200)
    private String dashboardName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Frequency frequency;

    @Column(name = "time_of_day", nullable = false, length = 5)
    private String timeOfDay;

    @Column(name = "day_of_week")
    private Integer dayOfWeek;

    @Column(name = "day_of_month")
    private Integer dayOfMonth;

    @Column(name = "time_zone", nullable = false, length = 64)
    private String timeZone;

    /** JSON array of addresses. */
    @Column(nullable = false, columnDefinition = "text")
    private String recipients;

    @Column(length = 500)
    private String note;

    @Column(nullable = false)
    private boolean enabled;

    @Column(name = "attach_pdf", nullable = false)
    private boolean attachPdf;

    @Column(name = "next_run_at")
    private Instant nextRunAt;

    @Column(name = "lease_until")
    private Instant leaseUntil;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "last_run_at")
    private Instant lastRunAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "last_status", length = 10)
    private Status lastStatus;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "last_manual_at")
    private Instant lastManualAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected ReportSchedule() {
    }

    public ReportSchedule(String ownerId, Instant now) {
        this.id = UUID.randomUUID();
        this.ownerId = ownerId;
        this.createdAt = now;
    }

    /** Sets what is sent, to whom and when; the next send time is worked out again. */
    public void define(String ownerName, UUID dashboardId, String dashboardName, Schedule schedule,
                       String recipientsJson, String note, boolean attachPdf, boolean enabled, Instant now) {
        this.ownerName = ownerName;
        this.dashboardId = dashboardId;
        this.dashboardName = dashboardName;
        this.frequency = schedule.frequency();
        this.timeOfDay = schedule.time().toString();
        this.dayOfWeek = schedule.dayOfWeek();
        this.dayOfMonth = schedule.dayOfMonth();
        this.timeZone = schedule.zone().getId();
        this.recipients = recipientsJson;
        this.note = note == null || note.isBlank() ? null : note.strip();
        this.attachPdf = attachPdf;
        this.enabled = enabled;
        this.attempts = 0;
        this.nextRunAt = enabled ? schedule.nextAfter(now) : null;
        this.updatedAt = now;
    }

    public Schedule schedule() {
        return new Schedule(frequency, LocalTime.parse(timeOfDay), dayOfWeek, dayOfMonth, ZoneId.of(timeZone));
    }

    /** Taken by a sender; nobody else picks it up until the lease runs out. */
    public void lease(Instant until) {
        this.leaseUntil = until;
    }

    /** A scheduled send finished (fully, or with some charts missing). */
    public void sent(Status status, String error, String dashboardName, Instant now) {
        this.lastRunAt = now;
        this.lastStatus = status;
        this.lastError = error;
        this.attempts = 0;
        this.leaseUntil = null;
        if (dashboardName != null) {
            this.dashboardName = dashboardName;
        }
        this.nextRunAt = enabled ? schedule().nextAfter(now) : null;
    }

    /** A scheduled send failed: try again soon, a few times, then wait for the next time. */
    public void failed(String error, Instant now) {
        this.lastRunAt = now;
        this.lastStatus = Status.FAILED;
        this.lastError = error;
        this.leaseUntil = null;
        this.attempts++;
        Instant regular = enabled ? schedule().nextAfter(now) : null;
        if (attempts < MAX_ATTEMPTS && regular != null) {
            Instant retry = now.plus(Duration.ofMinutes(5L * attempts));
            this.nextRunAt = retry.isBefore(regular) ? retry : regular;
        } else {
            this.attempts = 0;
            this.nextRunAt = regular;
        }
    }

    /** The dashboard is gone: nothing more to send. */
    public void dashboardDeleted(Instant now) {
        this.enabled = false;
        this.nextRunAt = null;
        this.leaseUntil = null;
        this.lastRunAt = now;
        this.lastStatus = Status.FAILED;
        this.lastError = "The dashboard was deleted, so this report was turned off.";
        this.updatedAt = now;
    }

    public void sentByHand(Instant now) {
        this.lastManualAt = now;
    }

    public UUID getId() { return id; }
    public String getOwnerId() { return ownerId; }
    public String getOwnerName() { return ownerName; }
    public UUID getDashboardId() { return dashboardId; }
    public String getDashboardName() { return dashboardName; }
    public Frequency getFrequency() { return frequency; }
    public String getTimeOfDay() { return timeOfDay; }
    public Integer getDayOfWeek() { return dayOfWeek; }
    public Integer getDayOfMonth() { return dayOfMonth; }
    public String getTimeZone() { return timeZone; }
    public String getRecipients() { return recipients; }
    public String getNote() { return note; }
    public boolean isEnabled() { return enabled; }
    public boolean isAttachPdf() { return attachPdf; }
    public Instant getNextRunAt() { return nextRunAt; }
    public Instant getLeaseUntil() { return leaseUntil; }
    public int getAttempts() { return attempts; }
    public Instant getLastRunAt() { return lastRunAt; }
    public Status getLastStatus() { return lastStatus; }
    public String getLastError() { return lastError; }
    public Instant getLastManualAt() { return lastManualAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public long getVersion() { return version; }
}
