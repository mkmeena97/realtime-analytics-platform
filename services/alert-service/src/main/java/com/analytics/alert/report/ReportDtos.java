package com.analytics.alert.report;

import com.analytics.alert.report.Schedule.Frequency;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ReportDtos {

    public static final int MAX_RECIPIENTS = 20;

    private ReportDtos() {
    }

    /**
     * @param time       HH:mm in {@code timeZone}
     * @param dayOfWeek  1 (Monday) to 7 (Sunday), for WEEKLY
     * @param dayOfMonth 1 to 28, for MONTHLY
     * @param timeZone   an IANA time zone such as Asia/Kolkata
     * @param note       a line shown at the top of the email
     * @param attachPdf  also attach the dashboard as a PDF
     * @param version    for updates: the version that was edited (a stale one is refused)
     */
    public record ReportRequest(@NotNull UUID dashboardId, @NotNull Frequency frequency,
                                @NotBlank @Pattern(regexp = "([01]\\d|2[0-3]):[0-5]\\d", message = "must be a time such as 09:00") String time,
                                @Min(1) @Max(7) Integer dayOfWeek, @Min(1) @Max(28) Integer dayOfMonth,
                                @NotBlank @Size(max = 64) String timeZone,
                                @NotEmpty @Size(max = MAX_RECIPIENTS) List<@NotBlank @Email @Size(max = 320) String> recipients,
                                @Size(max = 500) String note, Boolean attachPdf, Boolean enabled, Long version) {
    }

    public record ReportResponse(UUID id, UUID dashboardId, String dashboardName, Frequency frequency, String time,
                                 Integer dayOfWeek, Integer dayOfMonth, String timeZone, String scheduleText,
                                 List<String> recipients, String note, boolean attachPdf, boolean enabled, Instant nextRunAt,
                                 Instant lastRunAt, ReportSchedule.Status lastStatus, String lastError,
                                 Instant createdAt, Instant updatedAt, long version) {
    }

    public record RunResponse(UUID id, Instant startedAt, Instant finishedAt, ReportSchedule.Status status, boolean manual,
                              int recipientCount, int chartCount, String error) {
    }
}
