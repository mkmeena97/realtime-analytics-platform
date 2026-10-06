package com.analytics.gateway.web;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.test.StepVerifier;

import java.net.ConnectException;

import static org.assertj.core.api.Assertions.assertThat;

class DownstreamUnavailableHandlerTest {

    private final DownstreamUnavailableHandler handler = new DownstreamUnavailableHandler();

    @Test
    void refusedConnectionBecomesA503WithAClearMessage() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.post("/api/analytics/sources/x/rows"));
        var error = new RuntimeException("wrapped", new ConnectException("Connection refused"));

        handler.handle(exchange, error).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        StepVerifier.create(exchange.getResponse().getBodyAsString())
                .assertNext(body -> assertThat(body).contains("not available right now"))
                .verifyComplete();
    }

    @Test
    void otherErrorsAreLeftToTheDefaultHandler() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/me"));
        var error = new IllegalStateException("bug");

        StepVerifier.create(handler.handle(exchange, error)).expectError(IllegalStateException.class).verify();
    }
}
