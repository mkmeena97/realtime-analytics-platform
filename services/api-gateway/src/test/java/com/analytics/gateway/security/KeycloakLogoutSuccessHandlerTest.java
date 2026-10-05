package com.analytics.gateway.security;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.web.server.WebFilterExchange;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class KeycloakLogoutSuccessHandlerTest {

    private static final String END_SESSION = "http://localhost:8180/realms/analytics/protocol/openid-connect/logout";

    @Test
    void redirectsToKeycloakEndSessionWithIdTokenHintAndReturnAddress() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.post("http://localhost:5173/logout"));
        var idToken = new OidcIdToken("id-token-value", Instant.now(), Instant.now().plusSeconds(60), Map.of("sub", "user-1"));
        var authentication = new OAuth2AuthenticationToken(new DefaultOidcUser(List.of(), idToken), List.of(), "keycloak");

        new KeycloakLogoutSuccessHandler(END_SESSION)
                .onLogoutSuccess(new WebFilterExchange(exchange, ex -> Mono.empty()), authentication)
                .block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FOUND);
        assertThat(exchange.getResponse().getHeaders().getLocation()).isNotNull();
        String location = exchange.getResponse().getHeaders().getLocation().toString();
        assertThat(location)
                .startsWith(END_SESSION)
                .contains("client_id=analytics-gateway")
                .contains("id_token_hint=id-token-value")
                .contains("post_logout_redirect_uri=http://localhost:5173/");
    }
}
