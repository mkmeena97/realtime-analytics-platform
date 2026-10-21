package com.analytics.gateway.config;

import com.analytics.gateway.security.KeycloakLogoutSuccessHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenValidator;
import org.springframework.security.oauth2.client.oidc.authentication.ReactiveOidcIdTokenDecoderFactory;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ReactiveClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.server.DefaultServerOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoderFactory;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.authentication.HttpStatusServerEntryPoint;
import org.springframework.security.web.server.authentication.RedirectServerAuthenticationFailureHandler;
import org.springframework.security.web.server.authentication.RedirectServerAuthenticationSuccessHandler;
import org.springframework.security.web.server.csrf.CookieServerCsrfTokenRepository;
import org.springframework.security.web.server.csrf.CsrfToken;
import org.springframework.security.web.server.csrf.CsrfWebFilter;
import org.springframework.security.web.server.util.matcher.AndServerWebExchangeMatcher;
import org.springframework.security.web.server.util.matcher.NegatedServerWebExchangeMatcher;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatchers;
import org.springframework.security.web.server.csrf.ServerCsrfTokenRequestAttributeHandler;
import org.springframework.security.web.server.header.ReferrerPolicyServerHttpHeadersWriter;
import org.springframework.web.server.WebFilter;
import reactor.core.publisher.Mono;

/**
 * Backend-for-frontend security.
 * <ul>
 *   <li>Login is the OAuth2 authorization-code flow with PKCE against Keycloak, run by the gateway.</li>
 *   <li>Access and refresh tokens stay in the server-side session (Redis); the browser only holds an
 *       httpOnly session cookie, so page scripts can never read a token.</li>
 *   <li>Cookie-based sessions need CSRF protection: the SPA echoes the XSRF-TOKEN cookie in the
 *       X-XSRF-TOKEN header on every state-changing request.</li>
 *   <li>API calls without a session get 401 (never a redirect), and the SPA starts the login itself.</li>
 *   <li>Webhooks ({@code /api/hooks/**}) are called by other systems, not browsers: no login and no
 *       CSRF token, because they carry their own secret token, which the data source service checks.</li>
 * </ul>
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    /** Webhook deliveries from other systems. */
    static final String HOOKS = "/api/hooks/**";

    @Bean
    SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http,
                                                  ReactiveClientRegistrationRepository clientRegistrations,
                                                  GatewayProperties properties) {
        var authorizationRequestResolver = new DefaultServerOAuth2AuthorizationRequestResolver(clientRegistrations);
        authorizationRequestResolver.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());

        var csrfRepository = CookieServerCsrfTokenRepository.withHttpOnlyFalse();
        csrfRepository.setCookieCustomizer(cookie -> cookie
                .secure(properties.session().secureCookie())
                .sameSite("Lax")
                .path("/"));

        http
                .authorizeExchange(exchanges -> exchanges
                        .pathMatchers("/oauth2/**", "/login/oauth2/**", "/actuator/health", "/actuator/health/**").permitAll()
                        .pathMatchers(HOOKS).permitAll()
                        .anyExchange().authenticated())
                .oauth2Login(oauth -> oauth
                        .authorizationRequestResolver(authorizationRequestResolver)
                        .authenticationSuccessHandler(new RedirectServerAuthenticationSuccessHandler("/"))
                        .authenticationFailureHandler(new RedirectServerAuthenticationFailureHandler("/?login_error")))
                .logout(logout -> logout
                        .logoutSuccessHandler(new KeycloakLogoutSuccessHandler(properties.keycloak().endSessionEndpoint())))
                .csrf(csrf -> csrf
                        .requireCsrfProtectionMatcher(new AndServerWebExchangeMatcher(CsrfWebFilter.DEFAULT_CSRF_MATCHER,
                                new NegatedServerWebExchangeMatcher(ServerWebExchangeMatchers.pathMatchers(HOOKS))))
                        .csrfTokenRepository(csrfRepository)
                        .csrfTokenRequestHandler(new ServerCsrfTokenRequestAttributeHandler()))
                .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusServerEntryPoint(HttpStatus.UNAUTHORIZED)))
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'none'; frame-ancestors 'none'"))
                        .referrerPolicy(referrer -> referrer.policy(
                                ReferrerPolicyServerHttpHeadersWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN)));
        return http.build();
    }

    /** Makes sure the XSRF-TOKEN cookie is written on every response, so the SPA always has one. */
    @Bean
    WebFilter csrfCookieWebFilter() {
        return (exchange, chain) -> {
            Mono<CsrfToken> token = exchange.getAttributeOrDefault(CsrfToken.class.getName(), Mono.empty());
            return token.then(chain.filter(exchange));
        };
    }

    /**
     * ID tokens are checked against the public issuer URL. The provider is configured without
     * issuer-uri (to avoid startup discovery over the network), so the issuer check is added here.
     */
    @Bean
    ReactiveJwtDecoderFactory<ClientRegistration> idTokenDecoderFactory(GatewayProperties properties) {
        var factory = new ReactiveOidcIdTokenDecoderFactory();
        factory.setJwtValidatorFactory(registration -> new DelegatingOAuth2TokenValidator<>(
                new OidcIdTokenValidator(registration),
                new JwtIssuerValidator(properties.keycloak().issuer())));
        return factory;
    }
}
