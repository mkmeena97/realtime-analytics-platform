package com.analytics.alert.notify;

import com.analytics.alert.history.AlertEvent;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Announces a fired alert on Kafka (topic {@value #TOPIC}) through the outbox, in the same
 * transaction that records it. The realtime service shows it in the user's open pages.
 */
@Component
public class EventPublisher {

    public static final String TOPIC = "alert.events";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final OutboxRepository outbox;

    public EventPublisher(OutboxRepository outbox) {
        this.outbox = outbox;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void alertTriggered(AlertEvent event) {
        UUID eventId = UUID.randomUUID();
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", eventId.toString());
        envelope.put("type", "AlertTriggered");
        envelope.put("occurredAt", Instant.now().toString());
        envelope.put("ownerId", event.getOwnerId());
        envelope.put("alertId", event.getId().toString());
        envelope.put("ruleId", event.getRuleId().toString());
        envelope.put("ruleName", event.getRuleName());
        envelope.put("message", event.getMessage());
        outbox.save(new OutboxEvent(eventId, TOPIC, event.getOwnerId(), "AlertTriggered", JSON.writeValueAsString(envelope)));
    }

    @Bean
    static NewTopic alertEventsTopic(@Value("${app.kafka.partitions:3}") int partitions,
                                     @Value("${app.kafka.replicas:1}") int replicas) {
        return TopicBuilder.name(TOPIC).partitions(partitions).replicas(replicas).build();
    }
}
