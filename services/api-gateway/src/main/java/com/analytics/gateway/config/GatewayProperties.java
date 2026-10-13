package com.analytics.gateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "app")
public record GatewayProperties(Keycloak keycloak, Session session, List<String> allowedOrigins) {

    public GatewayProperties {
        allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
    }

    public record Keycloak(String publicUrl, String realm) {

        /** Issuer every token must carry, e.g. http://localhost:8180/realms/analytics */
        public String issuer() {
            return publicUrl + "/realms/" + realm;
        }

        public String endSessionEndpoint() {
            return issuer() + "/protocol/openid-connect/logout";
        }
    }

    public record Session(boolean secureCookie, int timeoutSeconds) {
    }
}
