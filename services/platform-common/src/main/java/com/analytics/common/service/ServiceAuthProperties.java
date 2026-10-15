package com.analytics.common.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The service's own Keycloak login, for calls between services that are not made for a signed-in
 * user (for example, loading a shared dashboard's data on the owner's behalf).
 *
 * @param tokenUri     Keycloak token endpoint (internal URL)
 * @param clientId     confidential client with a service account ("analytics-services")
 * @param clientSecret its secret (KEYCLOAK_SERVICE_CLIENT_SECRET)
 */
@ConfigurationProperties(prefix = "app.service-auth")
public record ServiceAuthProperties(String tokenUri, String clientId, String clientSecret) {
}
