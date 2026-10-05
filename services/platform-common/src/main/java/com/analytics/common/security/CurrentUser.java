package com.analytics.common.security;

import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * The signed-in user, taken from the validated Keycloak access token.
 *
 * @param id    stable Keycloak user id (the token's "sub" claim); store this, never the email
 * @param email the user's email, for display only
 * @param roles platform roles: ADMIN, ANALYST, VIEWER
 */
public record CurrentUser(String id, String email, Set<String> roles) {

    public static CurrentUser from(Jwt jwt) {
        Collection<String> roles = jwt.getClaimAsStringList(RoleClaims.CLAIM);
        return new CurrentUser(jwt.getSubject(), jwt.getClaimAsString("email"),
                Set.copyOf(roles == null ? List.of() : roles));
    }

    public boolean hasRole(String role) {
        return roles.contains(role);
    }

    public boolean isAdmin() {
        return hasRole(RoleClaims.ADMIN);
    }
}
