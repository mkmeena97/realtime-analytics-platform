package com.analytics.realtime.live;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;

/**
 * One live connection per open browser tab. The connection is opened through the API Gateway with
 * the user's access token (checked by Spring Security during the handshake) and is closed when that
 * token expires; the page then reconnects with a fresh token. So a signed-out or disabled user stops
 * receiving updates within one token lifetime (5 minutes).
 *
 * <p>The server only sends; anything the browser sends is ignored.
 */
@Component
public class LiveWebSocketHandler extends TextWebSocketHandler {

    /** Close codes the page understands (4000-4999 are free for applications). */
    public static final CloseStatus TOKEN_EXPIRED = new CloseStatus(4001, "Session expired");
    public static final CloseStatus TOO_MANY_TABS = new CloseStatus(4029, "Too many open live connections");
    public static final CloseStatus SERVER_FULL = new CloseStatus(4503, "Server busy");

    private static final Logger log = LoggerFactory.getLogger(LiveWebSocketHandler.class);
    private static final String USER = "userId";

    private final LiveSessions sessions;
    private final TaskScheduler scheduler;
    private final Map<String, ScheduledFuture<?>> expiries = new ConcurrentHashMap<>();

    public LiveWebSocketHandler(LiveSessions sessions, @Qualifier(WebSocketConfig.SCHEDULER) TaskScheduler scheduler) {
        this.sessions = sessions;
        this.scheduler = scheduler;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession rawSession) throws IOException {
        if (!(rawSession.getPrincipal() instanceof JwtAuthenticationToken token)) {
            rawSession.close(CloseStatus.POLICY_VIOLATION);
            return;
        }
        WebSocketSession session = LiveSessions.threadSafe(rawSession);
        Jwt jwt = token.getToken();
        String userId = jwt.getSubject();
        switch (sessions.add(userId, session)) {
            case USER_LIMIT -> {
                session.close(TOO_MANY_TABS);
                return;
            }
            case SERVER_FULL -> {
                session.close(SERVER_FULL);
                return;
            }
            case ACCEPTED -> { /* continue */ }
        }
        session.getAttributes().put(USER, userId);

        Instant expiresAt = jwt.getExpiresAt() == null ? Instant.now().plusSeconds(300) : jwt.getExpiresAt();
        expiries.put(session.getId(), scheduler.schedule(() -> closeQuietly(session, TOKEN_EXPIRED), expiresAt));
        LiveSessions.send(session, new TextMessage("{\"type\":\"Hello\"}"));
        log.debug("Live connection {} opened", session.getId());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        // The browser has nothing to say; ignore it.
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.debug("Live connection {} failed: {}", session.getId(), exception.getMessage());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        ScheduledFuture<?> expiry = expiries.remove(session.getId());
        if (expiry != null) {
            expiry.cancel(false);
        }
        Object userId = session.getAttributes().get(USER);
        if (userId != null) {
            sessions.remove(userId.toString(), session);
        }
    }

    private static void closeQuietly(WebSocketSession session, CloseStatus status) {
        try {
            if (session.isOpen()) {
                session.close(status);
            }
        } catch (IOException e) {
            log.debug("Could not close live connection {}", session.getId());
        }
    }
}
