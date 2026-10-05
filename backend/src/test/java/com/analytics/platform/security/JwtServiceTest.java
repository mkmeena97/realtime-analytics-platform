package com.analytics.platform.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SECRET = Base64.getEncoder().encodeToString(new byte[32]);
    private static final String OTHER_SECRET = Base64.getEncoder()
            .encodeToString("another-test-key-of-32-bytes-ok!".getBytes());

    private final UserDetails user = User.withUsername("analyst@example.com")
            .password("unused").roles("ANALYST").build();

    @Test
    void issuedTokenIsAcceptedAndCarriesTheEmail() {
        JwtService jwt = new JwtService(SECRET, 60);
        String token = jwt.generateToken(user);
        assertThat(jwt.validSubject(token)).contains("analyst@example.com");
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        String token = new JwtService(OTHER_SECRET, 60).generateToken(user);
        assertThat(new JwtService(SECRET, 60).validSubject(token)).isEmpty();
    }

    @Test
    void expiredTokenIsRejected() {
        JwtService jwt = new JwtService(SECRET, -1);
        assertThat(jwt.validSubject(jwt.generateToken(user))).isEmpty();
    }

    @Test
    void garbageIsRejected() {
        assertThat(new JwtService(SECRET, 60).validSubject("not-a-token")).isEmpty();
    }

    @Test
    void shortSecretIsRefusedAtStartup() {
        String shortSecret = Base64.getEncoder().encodeToString(new byte[16]);
        assertThatThrownBy(() -> new JwtService(shortSecret, 60)).isInstanceOf(IllegalStateException.class);
    }
}
