package com.analytics.alert.check;

import com.analytics.alert.rule.AlertRule;
import com.analytics.alert.rule.AlertRuleRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;

/**
 * Checks a data source's alert rules whenever its data changes (a file finished processing, an API
 * refresh found new data), and removes them when the source is deleted.
 */
@Component
public class DataSourceEventsListener {

    public static final String TOPIC = "datasource.events";

    private static final Logger log = LoggerFactory.getLogger(DataSourceEventsListener.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final AlertRuleRepository rules;
    private final AlertChecker checker;
    private final TransactionTemplate tx;

    public DataSourceEventsListener(AlertRuleRepository rules, AlertChecker checker, TransactionTemplate tx) {
        this.rules = rules;
        this.checker = checker;
        this.tx = tx;
    }

    @KafkaListener(topics = TOPIC)
    public void onEvent(String payload) {
        JsonNode event;
        UUID sourceId;
        try {
            event = JSON.readTree(payload);
            sourceId = UUID.fromString(event.path("dataSourceId").asString(""));
        } catch (JacksonException | IllegalArgumentException e) {
            log.warn("Ignoring an unreadable data source event");
            return;
        }
        String type = event.path("type").asString("");
        String ownerId = event.path("ownerId").asString("");
        switch (type) {
            case "DataSourceReady", "DataSourceRefreshed" -> {
                for (AlertRule rule : rules.findAllByDataSourceIdAndEnabledTrue(sourceId)) {
                    checker.check(rule);
                }
            }
            case "DataSourceDeleted" -> {
                Integer removed = tx.execute(status -> rules.deleteAllForSource(ownerId, sourceId));
                if (removed != null && removed > 0) {
                    log.info("Removed {} alert rule(s) of deleted data source {}", removed, sourceId);
                }
            }
            default -> { /* not relevant to alerts */ }
        }
    }
}
