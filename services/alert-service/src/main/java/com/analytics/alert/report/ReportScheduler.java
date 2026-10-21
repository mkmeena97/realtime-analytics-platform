package com.analytics.alert.report;

import com.analytics.alert.report.ReportSchedule.Status;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Sends reports when they are due. A due report is first leased in a short transaction (rows other
 * instances hold are skipped), then sent outside any transaction, then its next time is saved. If an
 * instance stops mid-send, the lease runs out and another one sends it.
 */
@Component
public class ReportScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReportScheduler.class);
    private static final int BATCH = 5;
    static final Duration LEASE = Duration.ofMinutes(15);
    private static final Duration RUN_RETENTION = Duration.ofDays(365);

    private final ReportScheduleRepository reports;
    private final ReportRunRepository runs;
    private final ReportRunner runner;
    private final TransactionTemplate tx;
    private final Clock clock;

    public ReportScheduler(ReportScheduleRepository reports, ReportRunRepository runs, ReportRunner runner,
                           PlatformTransactionManager transactions, Clock clock) {
        this.reports = reports;
        this.runs = runs;
        this.runner = runner;
        this.tx = new TransactionTemplate(transactions);
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.reports.poll-interval-ms:30000}", initialDelayString = "${app.reports.poll-interval-ms:30000}")
    public void poll() {
        try {
            while (runDue(clock.instant()) == BATCH) {
                // a full batch: there may be more due
            }
        } catch (RuntimeException e) {
            log.error("Sending due reports failed", e);
        }
    }

    /** Sends the reports due at {@code now}; returns how many were taken. */
    public int runDue(Instant now) {
        List<UUID> taken = tx.execute(status -> reports.lockDue(now, BATCH).stream()
                .peek(r -> r.lease(now.plus(LEASE)))
                .map(ReportSchedule::getId)
                .toList());
        if (taken == null) {
            return 0;
        }
        for (UUID id : taken) {
            ReportSchedule report = reports.findById(id).orElse(null);
            if (report == null) {
                continue;
            }
            ReportRunner.Outcome outcome;
            try {
                outcome = runner.send(report, ReportRunner.recipients(report.getRecipients()), false);
            } catch (RuntimeException e) {
                log.error("Report {} could not be sent", id, e);
                outcome = new ReportRunner.Outcome(Status.FAILED, "The report could not be sent.", null, false, true, null);
            }
            ReportRunner.Outcome result = outcome;
            // The next time is counted from whichever is later, so a report is never sent twice for one time.
            Instant end = clock.instant();
            Instant finished = end.isAfter(now) ? end : now;
            tx.executeWithoutResult(status -> reports.findById(id).ifPresent(fresh -> {
                if (result.dashboardGone()) {
                    fresh.dashboardDeleted(finished);
                } else if (result.status() == Status.FAILED && result.retryable()) {
                    fresh.failed(result.error(), finished);
                } else {
                    fresh.sent(result.status(), result.error(), result.dashboardName(), finished);
                }
            }));
        }
        return taken.size();
    }

    @Scheduled(cron = "0 40 3 * * *")
    public void cleanUp() {
        int removed = tx.execute(status -> runs.deleteOlderThan(clock.instant().minus(RUN_RETENTION)));
        if (removed > 0) {
            log.info("Removed {} old report sends", removed);
        }
    }
}
