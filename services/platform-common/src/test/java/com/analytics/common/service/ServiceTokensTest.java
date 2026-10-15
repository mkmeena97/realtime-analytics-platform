package com.analytics.common.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ServiceTokensTest {

    private static final String TOKEN_URI = "http://keycloak/realms/analytics/protocol/openid-connect/token";
    private final ServiceAuthProperties properties = new ServiceAuthProperties(TOKEN_URI, "analytics-services", "s3cret");

    private MockRestServiceServer server;
    private RestClient client;
    private MutableClock clock;

    static class MutableClock extends Clock {
        Instant now = Instant.parse("2026-10-15T10:00:00Z");
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = builder.build();
        clock = new MutableClock();
    }

    private void respondWith(String token, ExpectedCount count) {
        server.expect(count, requestTo(TOKEN_URI))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andExpect(content().formDataContains(java.util.Map.of(
                        "grant_type", "client_credentials", "client_id", "analytics-services", "client_secret", "s3cret")))
                .andRespond(withSuccess("{\"access_token\": \"" + token + "\", \"expires_in\": 300}", MediaType.APPLICATION_JSON));
    }

    @Test
    void reusesATokenUntilShortlyBeforeItExpires() {
        respondWith("t1", ExpectedCount.once());
        ServiceTokens tokens = new ServiceTokens(client, properties, clock);

        assertThat(tokens.get()).isEqualTo("t1");
        clock.now = clock.now.plusSeconds(200);
        assertThat(tokens.get()).isEqualTo("t1");
        server.verify();

        server.reset();
        respondWith("t2", ExpectedCount.once());
        clock.now = clock.now.plusSeconds(80); // 280 s: within 30 s of expiry
        assertThat(tokens.get()).isEqualTo("t2");
        server.verify();
    }

    @Test
    void keycloakProblemsBecomeServiceUnavailable() {
        server.expect(requestTo(TOKEN_URI)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        ServiceTokens tokens = new ServiceTokens(client, properties, clock);

        assertThatThrownBy(tokens::get).isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("not reachable");
    }
}
