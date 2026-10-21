package com.analytics.gateway.config;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;
import java.security.Principal;

@Configuration
public class RateLimitConfig {

    /** Rate limits are counted per signed-in user, or per client address when there is no user. The default. */
    @Bean
    @Primary
    KeyResolver userKeyResolver() {
        return exchange -> exchange.getPrincipal()
                .map(Principal::getName)
                .map(name -> "user:" + name)
                .switchIfEmpty(Mono.justOrEmpty(exchange.getRequest().getRemoteAddress())
                        .map(InetSocketAddress::getHostString)
                        .map(address -> "ip:" + address))
                .defaultIfEmpty("anonymous");
    }

    /** Webhook deliveries are counted per webhook (the path names the source), whoever sends them. */
    @Bean
    KeyResolver hookKeyResolver() {
        return exchange -> Mono.just("hook:" + exchange.getRequest().getPath().value());
    }
}
