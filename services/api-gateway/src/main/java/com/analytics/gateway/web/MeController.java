package com.analytics.gateway.web;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Tells the SPA who is signed in. Returns 401 when there is no session, which starts the login. */
@RestController
public class MeController {

    @GetMapping("/api/me")
    public Me me(@AuthenticationPrincipal OidcUser user) {
        List<String> roles = Objects.requireNonNullElse(user.getClaimAsStringList("roles"), List.of());
        String name = user.getFullName() != null ? user.getFullName() : user.getPreferredUsername();
        return new Me(user.getSubject(), name, user.getEmail(),
                roles.stream().filter(PLATFORM_ROLES::contains).sorted().toList());
    }

    /** Keycloak also lists its own built-in roles; only the platform's roles are passed on. */
    private static final Set<String> PLATFORM_ROLES = Set.of("ADMIN", "ANALYST", "VIEWER");

    public record Me(String id, String name, String email, List<String> roles) {
    }
}
