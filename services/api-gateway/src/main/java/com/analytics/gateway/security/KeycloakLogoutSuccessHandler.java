package com.analytics.gateway.security;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.server.WebFilterExchange;
import org.springframework.security.web.server.authentication.logout.ServerLogoutSuccessHandler;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;

import java.net.URI;

/**
 * After the gateway session is cleared, sends the browser to Keycloak's end-session endpoint so the
 * Keycloak SSO session (and every refresh token tied to it) ends too, then back to the app's home page.
 */
public class KeycloakLogoutSuccessHandler implements ServerLogoutSuccessHandler {

    private static final String CLIENT_ID = "analytics-gateway";

    private final String endSessionEndpoint;

    public KeycloakLogoutSuccessHandler(String endSessionEndpoint) {
        this.endSessionEndpoint = endSessionEndpoint;
    }

    @Override
    public Mono<Void> onLogoutSuccess(WebFilterExchange exchange, Authentication authentication) {
        URI requestUri = exchange.getExchange().getRequest().getURI();
        String appHome = UriComponentsBuilder.fromUri(requestUri)
                .replacePath("/").replaceQuery(null).fragment(null).build().toUriString();

        UriComponentsBuilder logout = UriComponentsBuilder.fromUriString(endSessionEndpoint)
                .queryParam("client_id", CLIENT_ID)
                .queryParam("post_logout_redirect_uri", appHome);
        if (authentication != null && authentication.getPrincipal() instanceof OidcUser user) {
            logout.queryParam("id_token_hint", user.getIdToken().getTokenValue());
        }

        var response = exchange.getExchange().getResponse();
        response.setStatusCode(HttpStatus.FOUND);
        response.getHeaders().setLocation(logout.encode().build().toUri());
        return response.setComplete();
    }
}
