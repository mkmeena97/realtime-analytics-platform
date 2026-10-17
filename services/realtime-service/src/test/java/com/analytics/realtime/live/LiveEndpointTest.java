package com.analytics.realtime.live;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.kafka.listener.auto-startup=false",
        "spring.kafka.admin.auto-create=false",
        "management.server.port=0",
        "management.tracing.sampling.probability=0",
        "management.otlp.metrics.export.enabled=false",
        "app.live.max-connections-per-user=2",
        "app.live.allowed-origins=http://localhost:5173"
})
class LiveEndpointTest {

    private static final String ORIGIN = "http://localhost:5173";

    @Value("${local.server.port}")
    int port;

    @Autowired
    LiveEventsListener listener;

    @Autowired
    LiveSessions sessions;

    @MockitoBean
    JwtDecoder jwtDecoder;

    @MockitoBean
    ViewersClient viewers;

    /** Collects what a test browser tab receives. */
    static class Tab extends TextWebSocketHandler {
        final BlockingQueue<String> messages = new LinkedBlockingQueue<>();
        final CompletableFuture<CloseStatus> closed = new CompletableFuture<>();

        @Override
        protected void handleTextMessage(WebSocketSession session, TextMessage message) {
            messages.add(message.getPayload());
        }

        @Override
        public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
            closed.complete(status);
        }

        String next() throws InterruptedException {
            return messages.poll(5, TimeUnit.SECONDS);
        }
    }

    @BeforeEach
    void tokens() {
        doThrow(new BadJwtException("bad token")).when(jwtDecoder).decode(anyString());
        token("alice-token", "alice", 300);
        token("dave-token", "dave", 300);
        token("bob-token", "bob", 300);
        token("short-token", "carol", 2);
        org.mockito.Mockito.when(viewers.viewersOf(org.mockito.ArgumentMatchers.any())).thenReturn(List.of());
    }

    private void token(String value, String subject, long lifetimeSeconds) {
        doReturn(Jwt.withTokenValue(value).header("alg", "RS256")
                .subject(subject).claim("roles", List.of("ANALYST"))
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(lifetimeSeconds)).build()).when(jwtDecoder).decode(value);
    }

    private WebSocketSession connect(Tab tab, String token, String origin) throws Exception {
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        if (token != null) {
            headers.setBearerAuth(token);
        }
        headers.setOrigin(origin);
        return new StandardWebSocketClient().execute(tab, headers, URI.create("ws://localhost:" + port + "/live"))
                .get(5, TimeUnit.SECONDS);
    }

    private static String event(String type, String owner, String source) {
        return """
                {"eventId": "e1", "type": "%s", "occurredAt": "2026-10-13T10:00:00Z",
                 "dataSourceId": "%s", "ownerId": "%s", "data": {"name": "Orders", "rowCount": 42}}
                """.formatted(type, source, owner);
    }

    @Test
    void ownersReceiveChangesToTheirOwnDataOnly() throws Exception {
        Tab alice = new Tab();
        Tab bob = new Tab();
        WebSocketSession a = connect(alice, "alice-token", ORIGIN);
        WebSocketSession b = connect(bob, "bob-token", ORIGIN);
        assertThat(alice.next()).isEqualTo("{\"type\":\"Hello\"}");
        assertThat(bob.next()).isEqualTo("{\"type\":\"Hello\"}");

        listener.onEvent(event("DataSourceRefreshed", "alice", "s1"));

        assertThat(alice.next()).contains("\"type\":\"DataSourceRefreshed\"")
                .contains("\"dataSourceId\":\"s1\"").contains("\"rowCount\":42")
                .doesNotContain("Orders").doesNotContain("ownerId");
        assertThat(bob.messages.poll(500, TimeUnit.MILLISECONDS)).isNull();
        a.close();
        b.close();
    }

    @Test
    void peopleADashboardIsSharedWithAreToldAboutDataChangesToo() throws Exception {
        java.util.UUID source = java.util.UUID.fromString("11111111-0000-0000-0000-000000000001");
        org.mockito.Mockito.when(viewers.viewersOf(source)).thenReturn(List.of("bob"));
        Tab bob = new Tab();
        WebSocketSession b = connect(bob, "bob-token", ORIGIN);
        bob.next();

        listener.onEvent(event("DataSourceRefreshFailed", "alice", source.toString()));
        listener.onEvent(event("DataSourceRefreshed", "alice", source.toString()));

        assertThat(bob.next()).contains("DataSourceRefreshed").contains(source.toString());
        assertThat(bob.messages.poll(300, TimeUnit.MILLISECONDS)).isNull();
        b.close();
    }

    @Test
    void firedAlertsReachOnlyTheirOwner() throws Exception {
        Tab alice = new Tab();
        Tab bob = new Tab();
        WebSocketSession a = connect(alice, "alice-token", ORIGIN);
        WebSocketSession b = connect(bob, "bob-token", ORIGIN);
        alice.next();
        bob.next();

        listener.onAlert("""
                {"type": "AlertTriggered", "ownerId": "alice", "alertId": "a1", "ruleId": "r1",
                 "ruleName": "Revenue watch", "message": "Revenue watch: Total revenue is 150, above your limit of 100."}""");

        assertThat(alice.next()).contains("\"type\":\"AlertTriggered\"").contains("above your limit of 100");
        assertThat(bob.messages.poll(300, TimeUnit.MILLISECONDS)).isNull();
        a.close();
        b.close();
    }

    @Test
    void internalAndUnknownEventsAreNotForwarded() throws Exception {
        Tab alice = new Tab();
        WebSocketSession a = connect(alice, "alice-token", ORIGIN);
        alice.next();

        listener.onEvent(event("SomethingInternal", "alice", "s1"));
        listener.onEvent("not json");
        listener.onEvent(event("DataSourceDeleted", "alice", "s2"));

        assertThat(alice.next()).contains("DataSourceDeleted").contains("s2");
        a.close();
    }

    @Test
    void connectionsWithoutAValidTokenAreRefused() {
        assertThatThrownBy(() -> connect(new Tab(), null, ORIGIN)).isInstanceOf(ExecutionException.class);
        assertThatThrownBy(() -> connect(new Tab(), "forged-token", ORIGIN)).isInstanceOf(ExecutionException.class);
    }

    @Test
    void otherWebsitesCannotOpenALiveConnection() {
        assertThatThrownBy(() -> connect(new Tab(), "alice-token", "https://evil.example"))
                .isInstanceOf(ExecutionException.class);
    }

    @Test
    void theConnectionClosesWhenTheTokenExpires() throws Exception {
        Tab carol = new Tab();
        connect(carol, "short-token", ORIGIN);

        CloseStatus status = carol.closed.get(10, TimeUnit.SECONDS);
        assertThat(status.getCode()).isEqualTo(4001);
    }

    @Test
    void openTabsPerUserAreLimited() throws Exception {
        Tab first = new Tab();
        Tab second = new Tab();
        Tab third = new Tab();
        WebSocketSession s1 = connect(first, "dave-token", ORIGIN);
        WebSocketSession s2 = connect(second, "dave-token", ORIGIN);
        connect(third, "dave-token", ORIGIN);

        assertThat(third.closed.get(5, TimeUnit.SECONDS).getCode()).isEqualTo(4029);
        assertThat(first.closed).isNotDone();
        s1.close();
        s2.close();
    }
}
