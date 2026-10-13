package com.analytics.gateway.web;

import com.analytics.gateway.config.GatewayProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class WebSocketOriginFilterTest {

    private final WebSocketOriginFilter filter = new WebSocketOriginFilter(
            new GatewayProperties(null, null, List.of("http://localhost:5173")));

    private boolean passes(MockServerHttpRequest request) {
        AtomicBoolean reached = new AtomicBoolean();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);
        filter.filter(exchange, e -> {
            reached.set(true);
            return Mono.empty();
        }).block();
        if (!reached.get()) {
            assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        }
        return reached.get();
    }

    @Test
    void liveConnectionsFromOurOwnPagesPass() {
        assertThat(passes(MockServerHttpRequest.get("/api/live")
                .header("Upgrade", "websocket").header("Origin", "http://localhost:5173").build())).isTrue();
    }

    @Test
    void liveConnectionsFromOtherSitesOrWithoutOriginAreRefused() {
        assertThat(passes(MockServerHttpRequest.get("/api/live")
                .header("Upgrade", "websocket").header("Origin", "https://evil.example").build())).isFalse();
        assertThat(passes(MockServerHttpRequest.get("/api/live").header("Upgrade", "websocket").build())).isFalse();
    }

    @Test
    void ordinaryRequestsAreNotAffected() {
        assertThat(passes(MockServerHttpRequest.get("/api/me").header("Origin", "https://evil.example").build())).isTrue();
    }
}
