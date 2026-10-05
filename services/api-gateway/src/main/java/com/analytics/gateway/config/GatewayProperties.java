package com.analytics.gateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record GatewayProperties(Keycloak keycloak, Session session) {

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
