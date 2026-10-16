package com.analytics.dashboard.events;

import com.analytics.dashboard.chart.ChartService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;

/**
 * Listens to the data source service's events. When a data source is deleted, its charts are removed
 * too, so users never keep charts that can no longer be drawn. Handling is idempotent: a repeated
 * event simply finds nothing left to delete.
 */
@Component
public class DataSourceEventsListener {

    public static final String TOPIC = "datasource.events";

    private static final Logger log = LoggerFactory.getLogger(DataSourceEventsListener.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ChartService charts;
    private final com.analytics.dashboard.starter.StarterService starters;

    public DataSourceEventsListener(ChartService charts, com.analytics.dashboard.starter.StarterService starters) {
        this.charts = charts;
        this.starters = starters;
    }

    @KafkaListener(topics = TOPIC)
    public void onEvent(String payload) {
        JsonNode event;
        try {
            event = JSON.readTree(payload);
        } catch (JacksonException e) {
            log.warn("Ignoring an unreadable data source event");
            return;
        }
        if (!"DataSourceDeleted".equals(event.path("type").asString(""))) {
            return;
        }
        String ownerId = event.path("ownerId").asString("");
        String sourceId = event.path("dataSourceId").asString("");
        if (ownerId.isEmpty() || sourceId.isEmpty()) {
            log.warn("Ignoring a DataSourceDeleted event without owner or source id");
            return;
        }
        UUID dataSourceId;
        try {
            dataSourceId = UUID.fromString(sourceId);
        } catch (IllegalArgumentException e) {
            log.warn("Ignoring a DataSourceDeleted event with an invalid source id");
            return;
        }
        int removed = charts.deleteChartsOfSource(ownerId, dataSourceId);
        starters.sourceDeleted(ownerId, dataSourceId);
        if (removed > 0) {
            log.info("Removed {} chart(s) of deleted data source {}", removed, dataSourceId);
        }
    }
}
