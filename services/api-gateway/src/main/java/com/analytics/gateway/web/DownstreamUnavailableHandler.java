package com.analytics.gateway.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebExceptionHandler;
import reactor.core.publisher.Mono;

import java.net.ConnectException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeoutException;

/**
 * When a service behind the gateway is down or too slow, answer 503 with a clear problem body
 * instead of a generic 500, so the frontend can tell the user what is happening.
 */
@Component
@Order(-2) // before Spring Boot's default error handler
public class DownstreamUnavailableHandler implements WebExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(DownstreamUnavailableHandler.class);

    static final String BODY = """
            {"type":"about:blank","title":"Service Unavailable","status":503,\
            "detail":"This part of the platform is not available right now. Please try again in a moment."}""";

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable error) {
        if (!isUnavailable(error) || exchange.getResponse().isCommitted()) {
            return Mono.error(error);
        }
        log.warn("Downstream service unavailable for {} {}: {}", exchange.getRequest().getMethod(),
                exchange.getRequest().getPath(), error.getMessage());
        var response = exchange.getResponse();
        response.setStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        response.getHeaders().set("Retry-After", "5");
        DataBuffer buffer = response.bufferFactory().wrap(BODY.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(buffer));
    }

    static boolean isUnavailable(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof ConnectException || t instanceof TimeoutException) {
                return true;
            }
        }
        return false;
    }
}
