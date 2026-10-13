package com.analytics.gateway.web;

import com.analytics.gateway.config.GatewayProperties;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.Set;

/**
 * Browsers send the session cookie with WebSocket requests from any website, and CSRF tokens do not
 * apply to them. So a WebSocket opening request must come from one of our own pages: its Origin
 * must be an allowed origin, otherwise it is refused before it reaches any service.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class WebSocketOriginFilter implements WebFilter {

    private final Set<String> allowed;

    public WebSocketOriginFilter(GatewayProperties properties) {
        this.allowed = Set.copyOf(properties.allowedOrigins());
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        HttpHeaders headers = exchange.getRequest().getHeaders();
        if ("websocket".equalsIgnoreCase(headers.getUpgrade())) {
            String origin = headers.getOrigin();
            if (origin == null || !allowed.contains(origin)) {
                exchange.getResponse().setStatusCode(HttpStatus.FORBIDDEN);
                return exchange.getResponse().setComplete();
            }
        }
        return chain.filter(exchange);
    }
}
