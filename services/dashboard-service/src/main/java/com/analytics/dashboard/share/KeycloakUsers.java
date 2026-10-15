package com.analytics.dashboard.share;

import com.analytics.common.service.ServiceTokens;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.Arrays;
import java.util.Optional;

/** Finds platform users by email in Keycloak, with the service's own identity (view-users only). */
@Component
public class KeycloakUsers {

    private static final Logger log = LoggerFactory.getLogger(KeycloakUsers.class);

    private final RestClient client;
    private final ServiceTokens tokens;

    public KeycloakUsers(RestClient.Builder builder, ServiceTokens tokens,
                         @Value("${app.keycloak.admin-url}") String adminUrl) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        this.client = builder.baseUrl(adminUrl).requestFactory(requestFactory).build();
        this.tokens = tokens;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record User(String id, String email, String firstName, String lastName, Boolean enabled) {

        public String displayName() {
            String name = ((firstName == null ? "" : firstName) + " " + (lastName == null ? "" : lastName)).strip();
            return name.isEmpty() ? email : name;
        }
    }

    /** The enabled user with exactly this email address, if any. */
    public Optional<User> findByEmail(String email) {
        try {
            User[] users = client.get()
                    .uri(b -> b.path("/users").queryParam("email", email).queryParam("exact", true).build())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.get())
                    .retrieve()
                    .body(User[].class);
            return users == null ? Optional.empty() : Arrays.stream(users)
                    .filter(u -> u.email() != null && u.email().equalsIgnoreCase(email) && !Boolean.FALSE.equals(u.enabled()))
                    .findFirst();
        } catch (RestClientException e) {
            log.warn("Could not look up a user in Keycloak: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Users cannot be looked up right now. Please try again shortly.");
        }
    }
}
