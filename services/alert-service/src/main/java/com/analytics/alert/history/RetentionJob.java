package com.analytics.alert.history;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

/** Removes metric points and alert records older than their retention period, once an hour. */
@Component
public class RetentionJob {

    private static final Logger log = LoggerFactory.getLogger(RetentionJob.class);

    private final MetricPointRepository points;
    private final AlertEventRepository events;
    private final Duration pointRetention;
    private final Duration eventRetention;

    public RetentionJob(MetricPointRepository points, AlertEventRepository events,
                        @Value("${app.alerts.history-retention:90d}") Duration pointRetention,
                        @Value("${app.alerts.event-retention:365d}") Duration eventRetention) {
        this.points = points;
        this.events = events;
        this.pointRetention = pointRetention;
        this.eventRetention = eventRetention;
    }

    @Scheduled(initialDelayString = "PT2M", fixedDelayString = "PT1H")
    @Transactional
    public void cleanUp() {
        Instant now = Instant.now();
        int removedPoints = points.deleteOlderThan(now.minus(pointRetention));
        int removedEvents = events.deleteOlderThan(now.minus(eventRetention));
        if (removedPoints + removedEvents > 0) {
            log.info("Removed {} old metric points and {} old alert records", removedPoints, removedEvents);
        }
    }
}
