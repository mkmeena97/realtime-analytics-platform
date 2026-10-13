package com.analytics.realtime.live;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The open live connections of this instance, grouped by user. Messages go only to the connections
 * of the user who owns the data. Sends are thread-safe and bounded: a client too slow to keep up is
 * disconnected (its page reconnects and reloads), so one slow browser cannot hold up the others.
 */
@Component
public class LiveSessions {

    private static final Logger log = LoggerFactory.getLogger(LiveSessions.class);
    private static final int SEND_TIME_LIMIT_MS = 5_000;
    private static final int BUFFER_LIMIT_BYTES = 256 * 1024;

    private final Map<String, Set<WebSocketSession>> byUser = new ConcurrentHashMap<>();
    private final AtomicInteger total = new AtomicInteger();
    private final LiveProperties properties;

    public LiveSessions(LiveProperties properties, MeterRegistry meters) {
        this.properties = properties;
        Gauge.builder("realtime.connections", total, AtomicInteger::get)
                .description("Open live browser connections")
                .register(meters);
    }

    public enum Admission { ACCEPTED, USER_LIMIT, SERVER_FULL }

    /** Wraps a connection so several threads can send to it safely, with a bounded buffer. */
    public static WebSocketSession threadSafe(WebSocketSession session) {
        return session instanceof ConcurrentWebSocketSessionDecorator ? session
                : new ConcurrentWebSocketSessionDecorator(session, SEND_TIME_LIMIT_MS, BUFFER_LIMIT_BYTES);
    }

    /** Adds a connection (already made {@link #threadSafe}), or says why it cannot be accepted. */
    public synchronized Admission add(String userId, WebSocketSession session) {
        if (total.get() >= properties.maxConnections()) {
            return Admission.SERVER_FULL;
        }
        Set<WebSocketSession> sessions = byUser.computeIfAbsent(userId, id -> ConcurrentHashMap.newKeySet());
        if (sessions.size() >= properties.maxConnectionsPerUser()) {
            return Admission.USER_LIMIT;
        }
        sessions.add(session);
        total.incrementAndGet();
        return Admission.ACCEPTED;
    }

    public synchronized void remove(String userId, WebSocketSession session) {
        Set<WebSocketSession> sessions = byUser.get(userId);
        if (sessions != null && sessions.removeIf(s -> s.getId().equals(session.getId()))) {
            total.decrementAndGet();
            if (sessions.isEmpty()) {
                byUser.remove(userId);
            }
        }
    }

    /** Sends a message to every open connection of one user. Returns how many received it. */
    public int sendToUser(String userId, String json) {
        Set<WebSocketSession> sessions = byUser.get(userId);
        if (sessions == null) {
            return 0;
        }
        int sent = 0;
        TextMessage message = new TextMessage(json);
        for (WebSocketSession session : sessions) {
            if (send(session, message)) {
                sent++;
            }
        }
        return sent;
    }

    /** Sends a WebSocket ping on every connection, keeping idle connections alive through proxies. */
    public void pingAll() {
        PingMessage ping = new PingMessage(ByteBuffer.allocate(0));
        byUser.values().forEach(sessions -> sessions.forEach(session -> send(session, ping)));
    }

    public int count() {
        return total.get();
    }

    static boolean send(WebSocketSession session, WebSocketMessage<?> message) {
        if (!session.isOpen()) {
            return false;
        }
        try {
            session.sendMessage(message);
            return true;
        } catch (IOException | IllegalStateException e) {
            log.debug("Could not send to live connection {}: {}", session.getId(), e.getMessage());
            return false;
        }
    }
}
