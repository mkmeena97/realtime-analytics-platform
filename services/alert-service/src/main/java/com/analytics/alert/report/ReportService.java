package com.analytics.alert.report;

import com.analytics.alert.report.ReportDataClient.ReportDataException;
import com.analytics.alert.report.ReportDtos.ReportRequest;
import com.analytics.alert.report.ReportDtos.ReportResponse;
import com.analytics.alert.report.ReportDtos.RunResponse;
import com.analytics.common.web.NotFoundException;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** A user's scheduled reports. Only their own dashboards can be scheduled; another user's report answers 404. */
@Service
public class ReportService {

    static final int MAX_REPORTS_PER_USER = 20;
    /** Sending to everyone by hand is allowed once per this period, so a report cannot be used to flood inboxes. */
    static final Duration MANUAL_SEND_GAP = Duration.ofMinutes(5);

    private final ReportScheduleRepository reports;
    private final ReportRunRepository runs;
    private final ReportDataClient data;
    private final ReportRunner runner;
    private final TransactionTemplate tx;
    private final Clock clock;

    public ReportService(ReportScheduleRepository reports, ReportRunRepository runs, ReportDataClient data,
                         ReportRunner runner, PlatformTransactionManager transactions, Clock clock) {
        this.reports = reports;
        this.runs = runs;
        this.data = data;
        this.runner = runner;
        this.tx = new TransactionTemplate(transactions);
        this.clock = clock;
    }

    public List<ReportResponse> list(String ownerId) {
        return reports.findByOwnerIdOrderByCreatedAtDesc(ownerId).stream().map(ReportService::toResponse).toList();
    }

    public ReportResponse get(String ownerId, UUID id) {
        return toResponse(find(ownerId, id));
    }

    public ReportResponse create(String ownerId, String ownerName, ReportRequest request) {
        if (reports.countByOwnerId(ownerId) >= MAX_REPORTS_PER_USER) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "You can have up to " + MAX_REPORTS_PER_USER + " scheduled reports. Delete one to add another.");
        }
        Schedule schedule = schedule(request);
        String dashboardName = dashboardName(ownerId, request.dashboardId());
        Instant now = clock.instant();
        ReportSchedule report = new ReportSchedule(ownerId, now);
        report.define(ownerName, request.dashboardId(), dashboardName, schedule, recipients(request), request.note(),
                Boolean.TRUE.equals(request.attachPdf()), request.enabled() == null || request.enabled(), now);
        return tx.execute(status -> toResponse(reports.save(report)));
    }

    public ReportResponse update(String ownerId, String ownerName, UUID id, ReportRequest request) {
        Schedule schedule = schedule(request);
        ReportSchedule existing = find(ownerId, id);
        String dashboardName = existing.getDashboardId().equals(request.dashboardId())
                ? existing.getDashboardName() : dashboardName(ownerId, request.dashboardId());
        return tx.execute(status -> {
            ReportSchedule report = find(ownerId, id);
            if (request.version() != null && request.version() != report.getVersion()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "This report was changed somewhere else. Reload the page to see the latest version.");
            }
            report.define(ownerName, request.dashboardId(), dashboardName, schedule, recipients(request), request.note(),
                    Boolean.TRUE.equals(request.attachPdf()), request.enabled() == null || request.enabled(), clock.instant());
            return toResponse(reports.saveAndFlush(report));
        });
    }

    public void delete(String ownerId, UUID id) {
        tx.executeWithoutResult(status -> reports.delete(find(ownerId, id)));
    }

    public List<RunResponse> runs(String ownerId, UUID id) {
        find(ownerId, id);
        return runs.findByScheduleIdOrderByStartedAtDesc(id, Limit.of(20)).stream().map(ReportService::toResponse).toList();
    }

    /**
     * Sends the report now, outside its schedule.
     *
     * @param toEveryone false sends a test to the owner only
     */
    public RunResponse sendNow(String ownerId, String ownerEmail, UUID id, boolean toEveryone) {
        ReportSchedule report = find(ownerId, id);
        Instant now = clock.instant();
        List<String> to;
        if (toEveryone) {
            if (report.getLastManualAt() != null && report.getLastManualAt().plus(MANUAL_SEND_GAP).isAfter(now)) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                        "This report was just sent to everyone. You can send it again in a few minutes.");
            }
            to = ReportRunner.recipients(report.getRecipients());
            tx.executeWithoutResult(status -> find(ownerId, id).sentByHand(now));
        } else {
            if (ownerEmail == null || ownerEmail.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Your account has no email address to send a test to.");
            }
            to = List.of(ownerEmail);
        }
        ReportRunner.Outcome outcome = runner.send(report, to, true);
        if (outcome.dashboardGone()) {
            tx.executeWithoutResult(status -> reports.findById(id).ifPresent(r -> r.dashboardDeleted(clock.instant())));
        }
        return toResponse(outcome.run());
    }

    // ---------- Helpers ----------

    private ReportSchedule find(String ownerId, UUID id) {
        return reports.findByIdAndOwnerId(id, ownerId).orElseThrow(() -> new NotFoundException("Report not found."));
    }

    static Schedule schedule(ReportRequest request) {
        ZoneId zone;
        try {
            zone = ZoneId.of(request.timeZone().strip());
        } catch (DateTimeException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a time zone from the list.");
        }
        try {
            return new Schedule(request.frequency(), LocalTime.parse(request.time()), request.dayOfWeek(), request.dayOfMonth(), zone);
        } catch (IllegalArgumentException | DateTimeException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    private static String recipients(ReportRequest request) {
        List<String> clean = request.recipients().stream()
                .map(r -> r.strip().toLowerCase(Locale.ROOT))
                .distinct()
                .toList();
        return ReportRunner.recipientsJson(clean);
    }

    private String dashboardName(String ownerId, UUID dashboardId) {
        try {
            return data.dashboard(ownerId, dashboardId).path("name").asString("Dashboard");
        } catch (ReportDataException e) {
            if (e.kind() == ReportDataException.Kind.NOT_FOUND) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That dashboard was not found. You can schedule your own dashboards.");
            }
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Dashboards cannot be loaded right now. Please try again shortly.");
        }
    }

    static ReportResponse toResponse(ReportSchedule r) {
        return new ReportResponse(r.getId(), r.getDashboardId(), r.getDashboardName(), r.getFrequency(), r.getTimeOfDay(),
                r.getDayOfWeek(), r.getDayOfMonth(), r.getTimeZone(), r.schedule().describe(),
                ReportRunner.recipients(r.getRecipients()), r.getNote(), r.isAttachPdf(), r.isEnabled(), r.getNextRunAt(), r.getLastRunAt(),
                r.getLastStatus(), r.getLastError(), r.getCreatedAt(), r.getUpdatedAt(), r.getVersion());
    }

    static RunResponse toResponse(ReportRun run) {
        return new RunResponse(run.getId(), run.getStartedAt(), run.getFinishedAt(), run.getStatus(), run.isManual(),
                run.getRecipientCount(), run.getChartCount(), run.getError());
    }
}
