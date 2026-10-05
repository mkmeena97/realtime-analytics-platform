package com.analytics.gateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.session.data.redis.config.annotation.web.server.EnableRedisWebSession;
import org.springframework.web.server.session.CookieWebSessionIdResolver;
import org.springframework.web.server.session.WebSessionIdResolver;

import java.time.Duration;

/**
 * Sessions live in Redis, so users stay signed in across gateway restarts and every gateway instance
 * sees the same sessions. The cookie is httpOnly (no script access), SameSite=Lax, and Secure over HTTPS.
 */
@Configuration
@EnableRedisWebSession(maxInactiveIntervalInSeconds = 1800, redisNamespace = "analytics:gateway:session")
public class SessionConfig {

    public static final String COOKIE_NAME = "ANALYTICS_SESSION";

    @Bean
    WebSessionIdResolver webSessionIdResolver(GatewayProperties properties) {
        CookieWebSessionIdResolver resolver = new CookieWebSessionIdResolver();
        resolver.setCookieName(COOKIE_NAME);
        resolver.setCookieMaxAge(Duration.ofSeconds(-1)); // session cookie: removed when the browser closes
        resolver.addCookieInitializer(cookie -> cookie
                .httpOnly(true)
                .secure(properties.session().secureCookie())
                .sameSite("Lax")
                .path("/"));
        return resolver;
    }
}
