package com.analytics.alert.report;

import com.analytics.alert.report.ReportContent.Report;
import com.analytics.alert.report.ReportDataClient.ReportDataException;
import com.analytics.alert.report.ReportSchedule.Status;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Sends one report: loads the dashboard and its data, draws it, and emails each recipient on their
 * own (so nobody sees who else gets it). Records the send.
 */
@Component
public class ReportRunner {

    private static final Logger log = LoggerFactory.getLogger(ReportRunner.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ReportContent content;
    private final ReportMailer mailer;
    private final JavaMailSender mail;
    private final ReportRunRepository runs;
    private final Clock clock;

    public ReportRunner(ReportContent content, ReportMailer mailer, JavaMailSender mail, ReportRunRepository runs, Clock clock) {
        this.content = content;
        this.mailer = mailer;
        this.mail = mail;
        this.runs = runs;
        this.clock = clock;
    }

    /** What a send came to. {@code dashboardGone} means the report should be turned off. */
    public record Outcome(Status status, String error, String dashboardName, boolean dashboardGone, boolean retryable, ReportRun run) {
    }

    static List<String> recipients(String json) {
        return JSON.readValue(json, new TypeReference<List<String>>() { });
    }

    static String recipientsJson(List<String> recipients) {
        return JSON.writeValueAsString(recipients);
    }

    /** @param to who gets it this time: everyone on the report, or only the owner for a test */
    public Outcome send(ReportSchedule report, List<String> to, boolean manual) {
        Instant started = clock.instant();
        Report built;
        try {
            built = content.build(report.getOwnerId(), report.getDashboardId());
        } catch (ReportDataException e) {
            boolean gone = e.kind() == ReportDataException.Kind.NOT_FOUND;
            String error = gone ? "The dashboard was deleted." : e.getMessage();
            return record(report, started, Status.FAILED, manual, to.size(), 0, error, null, gone, !gone);
        }
        // If every chart failed because a service was down, the email would be empty: try again later.
        if (!built.blocks().isEmpty() && built.failedBecauseUnavailable() == built.blocks().size()) {
            return record(report, started, Status.FAILED, manual, to.size(), built.blocks().size(),
                    "The chart data could not be loaded right now.", built.dashboardName(), false, true);
        }

        byte[] pdf = null;
        if (report.isAttachPdf()) {
            try {
                pdf = DashboardPdf.render(built, started, report.schedule().zone());
            } catch (RuntimeException e) {
                log.warn("Could not make the PDF for report {}", report.getId(), e);
            }
        }
        List<String> failed = new ArrayList<>();
        String lastMailError = null;
        for (String recipient : to) {
            try {
                mail.send(mailer.message(built, report.getDashboardId(), recipient, report.getOwnerName(), report.getNote(),
                        started, report.schedule().zone(), pdf));
            } catch (MailException | jakarta.mail.MessagingException e) {
                log.warn("Could not send report {} to a recipient: {}", report.getId(), e.getMessage());
                failed.add(recipient);
                lastMailError = e.getMessage();
            }
        }
        int charts = built.blocks().size();
        if (failed.size() == to.size()) {
            return record(report, started, Status.FAILED, manual, to.size(), charts,
                    "The email could not be sent: " + lastMailError, built.dashboardName(), false, true);
        }
        List<String> problems = new ArrayList<>();
        if (!failed.isEmpty()) {
            problems.add("Could not send to " + String.join(", ", failed) + ".");
        }
        if (report.isAttachPdf() && pdf == null) {
            problems.add("The PDF could not be attached.");
        }
        if (built.missing() > 0) {
            problems.add(built.missing() == 1 ? "1 chart could not be included." : built.missing() + " charts could not be included.");
        }
        Status status = problems.isEmpty() ? Status.SENT : Status.PARTIAL;
        return record(report, started, status, manual, to.size() - failed.size(), charts,
                problems.isEmpty() ? null : String.join(" ", problems), built.dashboardName(), false, false);
    }

    private Outcome record(ReportSchedule report, Instant started, Status status, boolean manual, int recipients, int charts,
                           String error, String dashboardName, boolean gone, boolean retryable) {
        ReportRun run = runs.save(new ReportRun(report.getId(), started, clock.instant(), status, manual, recipients, charts, error));
        return new Outcome(status, error, dashboardName, gone, retryable, run);
    }

}
