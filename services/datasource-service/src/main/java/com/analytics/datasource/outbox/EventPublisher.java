package com.analytics.datasource.outbox;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Records an event in the outbox, inside the caller's transaction. If the transaction rolls back,
 * the event disappears with it; if it commits, the relay is guaranteed to deliver it.
 */
@Component
public class EventPublisher {

    public static final String TOPIC = "datasource.events";

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final OutboxRepository outbox;

    public EventPublisher(OutboxRepository outbox) {
        this.outbox = outbox;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(String eventType, UUID dataSourceId, String ownerId, Map<String, Object> data) {
        UUID eventId = UUID.randomUUID();
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", eventId.toString());
        envelope.put("type", eventType);
        envelope.put("occurredAt", Instant.now().toString());
        envelope.put("dataSourceId", dataSourceId.toString());
        envelope.put("ownerId", ownerId);
        envelope.put("data", data);
        outbox.save(new OutboxEvent(eventId, TOPIC, dataSourceId.toString(), eventType, MAPPER.writeValueAsString(envelope)));
    }
}
