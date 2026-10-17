package com.analytics.alert.history;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** One time an alert fired: what was said, whether it was seen, and how its email went. */
@Entity
@Table(name = "alert_events")
public class AlertEvent {

    public enum EmailStatus { NONE, PENDING, SENT, FAILED }

    static final int MAX_EMAIL_ATTEMPTS = 6;

    @Id
    private UUID id;

    @Column(name = "rule_id", nullable = false, updatable = false)
    private UUID ruleId;

    @Column(name = "owner_id", nullable = false, updatable = false, length = 64)
    private String ownerId;

    @Column(name = "rule_name", nullable = false, length = 200)
    private String ruleName;

    @Column(nullable = false, length = 1000)
    private String message;

    @Column(nullable = false)
    private double value;

    @Column(name = "previous_value")
    private Double previousValue;

    @Column(name = "triggered_at", nullable = false)
    private Instant triggeredAt;

    @Column(name = "read_at")
    private Instant readAt;

    @Column(name = "email_to", length = 320)
    private String emailTo;

    @Enumerated(EnumType.STRING)
    @Column(name = "email_status", nullable = false, length = 10)
    private EmailStatus emailStatus;

    @Column(name = "email_attempts", nullable = false)
    private int emailAttempts;

    @Column(name = "email_next_attempt_at")
    private Instant emailNextAttemptAt;

    @Column(name = "email_error", length = 500)
    private String emailError;

    protected AlertEvent() {
        // for JPA
    }

    public AlertEvent(UUID ruleId, String ownerId, String ruleName, String message, double value, Double previousValue,
                      Instant triggeredAt, String emailTo) {
        this.id = UUID.randomUUID();
        this.ruleId = ruleId;
        this.ownerId = ownerId;
        this.ruleName = ruleName;
        this.message = message.length() > 1000 ? message.substring(0, 1000) : message;
        this.value = value;
        this.previousValue = previousValue;
        this.triggeredAt = triggeredAt;
        this.emailTo = emailTo;
        this.emailStatus = emailTo == null ? EmailStatus.NONE : EmailStatus.PENDING;
        this.emailNextAttemptAt = emailTo == null ? null : triggeredAt;
    }

    public void read(Instant now) {
        if (readAt == null) {
            readAt = now;
        }
    }

    public void emailSent() {
        this.emailStatus = EmailStatus.SENT;
        this.emailNextAttemptAt = null;
        this.emailError = null;
    }

    /** Retries with growing waits (1, 2, 4, 8, 16 minutes), then gives up. */
    public void emailFailed(String error, Instant now) {
        this.emailAttempts++;
        this.emailError = error == null ? null : error.length() > 500 ? error.substring(0, 500) : error;
        if (emailAttempts >= MAX_EMAIL_ATTEMPTS) {
            this.emailStatus = EmailStatus.FAILED;
            this.emailNextAttemptAt = null;
        } else {
            this.emailNextAttemptAt = now.plus(Duration.ofMinutes(1L << (emailAttempts - 1)));
        }
    }

    public UUID getId() { return id; }
    public UUID getRuleId() { return ruleId; }
    public String getOwnerId() { return ownerId; }
    public String getRuleName() { return ruleName; }
    public String getMessage() { return message; }
    public double getValue() { return value; }
    public Double getPreviousValue() { return previousValue; }
    public Instant getTriggeredAt() { return triggeredAt; }
    public Instant getReadAt() { return readAt; }
    public String getEmailTo() { return emailTo; }
    public EmailStatus getEmailStatus() { return emailStatus; }
    public int getEmailAttempts() { return emailAttempts; }
    public String getEmailError() { return emailError; }
}
