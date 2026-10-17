package com.analytics.alert.check;

import com.analytics.alert.history.AlertEvent;
import com.analytics.alert.history.AlertEventRepository;
import com.analytics.alert.history.MetricPoint;
import com.analytics.alert.history.MetricPointRepository;
import com.analytics.alert.notify.EventPublisher;
import com.analytics.alert.rule.AlertRule;
import com.analytics.alert.rule.AlertRuleRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.UUID;

/**
 * Checks a rule: computes its number, stores it for the trend, and when the condition holds (and
 * the cool-down has passed) records the alert, announces it in the app and queues its email.
 */
@Component
public class AlertChecker {

    private static final Logger log = LoggerFactory.getLogger(AlertChecker.class);

    private final AlertRuleRepository rules;
    private final MetricPointRepository points;
    private final AlertEventRepository events;
    private final EventPublisher publisher;
    private final MetricClient metrics;
    private final TransactionTemplate tx;

    public AlertChecker(AlertRuleRepository rules, MetricPointRepository points, AlertEventRepository events,
                        EventPublisher publisher, MetricClient metrics, TransactionTemplate tx) {
        this.rules = rules;
        this.points = points;
        this.events = events;
        this.publisher = publisher;
        this.metrics = metrics;
        this.tx = tx;
    }

    /** Computes the number and records the result. Returns true when an alert fired. */
    public boolean check(AlertRule rule) {
        Double value;
        try {
            value = metrics.value(rule);
        } catch (MetricClient.MetricException e) {
            failed(rule.getId(), e.getMessage());
            return false;
        }
        return record(rule.getId(), value);
    }

    /** Records an already computed number (used when a rule is saved, which computes it first). */
    public boolean record(UUID ruleId, Double value) {
        Boolean fired = tx.execute(status -> rules.lockById(ruleId).map(rule -> {
            Instant now = Instant.now();
            if (value == null) {
                rule.checkFailed("There is no data to compute this number from (for example, every row is filtered out).", now);
                return false;
            }
            Double previous = rule.getLastValue();
            boolean met = Conditions.met(rule.getCondition(), rule.getThreshold(), value, previous);
            points.save(new MetricPoint(ruleId, now, value));
            if (!rule.checked(value, met, now)) {
                return false;
            }
            String message = rule.getName() + ": " + label(rule) + " in " + rule.getDataSourceName() + " "
                    + Conditions.describe(rule.getCondition(), rule.getThreshold(), value, previous) + ".";
            AlertEvent event = events.save(new AlertEvent(rule.getId(), rule.getOwnerId(), rule.getName(), message, value,
                    previous, now, rule.isNotifyEmail() ? rule.getOwnerEmail() : null));
            publisher.alertTriggered(event);
            return true;
        }).orElse(false));
        if (Boolean.TRUE.equals(fired)) {
            log.info("Alert rule {} fired", ruleId);
        }
        return Boolean.TRUE.equals(fired);
    }

    private void failed(UUID ruleId, String message) {
        tx.executeWithoutResult(status -> rules.lockById(ruleId).ifPresent(rule -> rule.checkFailed(message, Instant.now())));
    }

    /** "Total revenue", "Number of rows", ... */
    public static String label(AlertRule rule) {
        String column = rule.getMeasureColumn();
        if (column == null) {
            return "Number of rows";
        }
        return switch (rule.getAggregation()) {
            case COUNT -> "Count of " + column;
            case COUNT_DISTINCT -> "Distinct " + column;
            case SUM -> "Total " + column;
            case AVG -> "Average " + column;
            case MIN -> "Lowest " + column;
            case MAX -> "Highest " + column;
        };
    }
}
