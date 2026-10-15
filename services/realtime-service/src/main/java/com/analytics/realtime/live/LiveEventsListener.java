package com.analytics.realtime.live;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.Set;
import java.util.UUID;

/**
 * Turns data source events into short messages for the owner's open pages. Only what a page needs
 * to decide whether to reload is sent; the data itself is always fetched through the normal,
 * authorized API.
 */
@Component
public class LiveEventsListener {

    public static final String TOPIC = "datasource.events";

    /** Events the browser cares about. */
    static final Set<String> FORWARDED = Set.of("DataSourceReady", "DataSourceRefreshed", "DataSourceDeleted",
            "DataSourceFailed", "DataSourceRefreshFailed", "DataSourceOriginalDiscarded");

    /** Changes shown on shared dashboards; other events concern only the owner. */
    static final Set<String> DATA_CHANGED = Set.of("DataSourceReady", "DataSourceRefreshed");

    private static final Logger log = LoggerFactory.getLogger(LiveEventsListener.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final LiveSessions sessions;
    private final ViewersClient viewers;

    public LiveEventsListener(LiveSessions sessions, ViewersClient viewers) {
        this.sessions = sessions;
        this.viewers = viewers;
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
        String type = event.path("type").asString("");
        String ownerId = event.path("ownerId").asString("");
        String sourceId = event.path("dataSourceId").asString("");
        if (!FORWARDED.contains(type) || ownerId.isEmpty() || sourceId.isEmpty()) {
            return;
        }

        ObjectNode message = JSON.createObjectNode()
                .put("type", type)
                .put("dataSourceId", sourceId)
                .put("occurredAt", event.path("occurredAt").asString(""));
        JsonNode rowCount = event.path("data").path("rowCount");
        if (rowCount.isNumber()) {
            message.put("rowCount", rowCount.asLong());
        }
        String json = message.toString();
        sessions.sendToUser(ownerId, json);

        // People the owner shared a dashboard with see this data too.
        if (DATA_CHANGED.contains(type)) {
            UUID source;
            try {
                source = UUID.fromString(sourceId);
            } catch (IllegalArgumentException e) {
                return;
            }
            for (String viewer : viewers.viewersOf(source)) {
                if (!viewer.equals(ownerId)) {
                    sessions.sendToUser(viewer, json);
                }
            }
        }
    }
}
