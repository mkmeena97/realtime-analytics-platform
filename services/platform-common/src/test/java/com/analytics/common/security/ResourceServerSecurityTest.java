package com.analytics.common.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ResourceServerSecurityTest {

    private final Jwt jwt = Jwt.withTokenValue("token")
            .header("alg", "RS256")
            .subject("user-123")
            .claim("email", "analyst@example.com")
            .claim("roles", List.of("ANALYST", "VIEWER"))
            .issuedAt(Instant.now())
            .expiresAt(Instant.now().plusSeconds(300))
            .build();

    @Test
    void rolesClaimBecomesSpringRoles() {
        var authentication = new ResourceServerSecurityAutoConfiguration().jwtAuthenticationConverter().convert(jwt);
        // Spring Security 7 also adds a FACTOR_BEARER authority recording how the user authenticated.
        assertThat(authentication.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .contains("ROLE_ANALYST", "ROLE_VIEWER")
                .doesNotContain("ROLE_ADMIN")
                .allMatch(a -> a.startsWith("ROLE_") || a.startsWith("FACTOR_"));
    }

    @Test
    void currentUserIsReadFromToken() {
        CurrentUser user = CurrentUser.from(jwt);
        assertThat(user.id()).isEqualTo("user-123");
        assertThat(user.email()).isEqualTo("analyst@example.com");
        assertThat(user.hasRole("ANALYST")).isTrue();
        assertThat(user.isAdmin()).isFalse();
    }

    @Test
    void missingRolesClaimMeansNoRoles() {
        Jwt noRoles = Jwt.withTokenValue("t").header("alg", "RS256").subject("u").build();
        assertThat(CurrentUser.from(noRoles).roles()).isEmpty();
    }
}
