package com.analytics.realtime.live;

import com.analytics.common.service.ServiceTokens;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Asks the dashboard service who else may see a source's data (people a dashboard using it was
 * shared with), so their open pages update live too. Answers are cached briefly; if the dashboard
 * service cannot be reached, only the owner is notified and shared pages catch up on their next reload.
 */
@Component
public class ViewersClient {

    private static final Logger log = LoggerFactory.getLogger(ViewersClient.class);
    private static final Duration CACHE_FOR = Duration.ofSeconds(30);
    private static final int MAX_CACHED = 10_000;

    private final RestClient client;
    private final ServiceTokens tokens;
    private final Clock clock = Clock.systemUTC();
    private final Map<UUID, Cached> cache = new ConcurrentHashMap<>();

    private record Cached(List<String> viewers, Instant until) {
    }

    public ViewersClient(RestClient.Builder builder, ServiceTokens tokens,
                         @Value("${app.dashboard-service.url}") String url) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(2));
        requestFactory.setReadTimeout(Duration.ofSeconds(3));
        this.client = builder.baseUrl(url).requestFactory(requestFactory).build();
        this.tokens = tokens;
    }

    public List<String> viewersOf(UUID sourceId) {
        Instant now = clock.instant();
        Cached cached = cache.get(sourceId);
        if (cached != null && now.isBefore(cached.until())) {
            return cached.viewers();
        }
        try {
            String[] viewers = client.get()
                    .uri("/internal/sources/{id}/viewers", sourceId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.get())
                    .retrieve()
                    .body(String[].class);
            List<String> result = viewers == null ? List.of() : Arrays.asList(viewers);
            if (cache.size() >= MAX_CACHED) {
                cache.clear();
            }
            cache.put(sourceId, new Cached(result, now.plus(CACHE_FOR)));
            return result;
        } catch (RestClientException | org.springframework.web.server.ResponseStatusException e) {
            log.warn("Could not ask who else sees data source {}: {}", sourceId, e.getMessage());
            return List.of();
        }
    }
}
