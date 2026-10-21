package com.analytics.gateway;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.util.List;

import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockOidcLogin;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.springSecurity;

@SpringBootTest(properties = {
        "KEYCLOAK_GATEWAY_CLIENT_SECRET=test-secret",
        "REDIS_PASSWORD=test",
        "management.tracing.sampling.probability=0",
        "management.otlp.metrics.export.enabled=false"
})
class GatewaySecurityTest {

    @Autowired
    ApplicationContext context;

    WebTestClient client;

    @BeforeEach
    void setUp() {
        client = WebTestClient.bindToApplicationContext(context)
                .apply(springSecurity())
                .configureClient()
                .build();
    }

    @Test
    void apiWithoutSessionGets401NotARedirect() {
        client.get().uri("/api/me").exchange().expectStatus().isUnauthorized();
        client.get().uri("/api/datasources").exchange().expectStatus().isUnauthorized();
    }

    @Test
    void meReturnsTheSignedInUserWithPlatformRolesOnly() {
        client.mutateWith(mockOidcLogin().idToken(token -> token
                        .subject("user-1")
                        .claim("email", "admin@example.com")
                        .claim("name", "Ada Admin")
                        .claim("roles", List.of("ADMIN", "default-roles-analytics", "offline_access"))))
                .get().uri("/api/me")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.id").isEqualTo("user-1")
                .jsonPath("$.email").isEqualTo("admin@example.com")
                .jsonPath("$.roles").isEqualTo(List.of("ADMIN"));
    }

    @Test
    void stateChangingRequestWithoutCsrfTokenIsRejected() {
        client.mutateWith(mockOidcLogin())
                .post().uri("/logout")
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    void responsesCarrySecurityHeaders() {
        client.get().uri("/api/me").exchange()
                .expectHeader().valueEquals("X-Content-Type-Options", "nosniff")
                .expectHeader().exists("Content-Security-Policy");
    }

    @Test
    void webhooksNeedNoSessionOrCsrfTokenButOtherApiCallsStillDo() {
        client.post().uri("/api/hooks/2f1d0f8e-1111-4222-8333-444455556666")
                .header("X-Webhook-Token", "whk_test").bodyValue("{\"a\": 1}")
                .exchange()
                .expectStatus().value(status -> org.assertj.core.api.Assertions.assertThat(status).isNotIn(401, 403));
        client.mutateWith(mockOidcLogin()).post().uri("/api/datasources/push").bodyValue("{}")
                .exchange().expectStatus().isForbidden();
    }
}
