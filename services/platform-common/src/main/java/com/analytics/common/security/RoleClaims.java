package com.analytics.common.security;

/** Names shared with the Keycloak realm configuration (infra/keycloak/analytics-realm.json). */
public final class RoleClaims {

    /** Token claim that lists the user's realm roles. */
    public static final String CLAIM = "roles";

    public static final String ADMIN = "ADMIN";
    public static final String ANALYST = "ANALYST";
    public static final String VIEWER = "VIEWER";

    private RoleClaims() {
    }
}
