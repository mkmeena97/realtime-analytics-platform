package com.analytics.dashboard.share;

import com.analytics.common.service.ServiceTokens;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.util.UUID;

/** Asks the analytics service for chart data on an owner's behalf, with the service's own identity. */
@Component
public class AnalyticsClient {

    private static final Logger log = LoggerFactory.getLogger(AnalyticsClient.class);

    private final RestClient client;
    private final ServiceTokens tokens;

    public AnalyticsClient(RestClient.Builder builder, ServiceTokens tokens,
                           @Value("${app.analytics-service.url}") String url) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(2));
        requestFactory.setReadTimeout(Duration.ofSeconds(30));
        this.client = builder.baseUrl(url).requestFactory(requestFactory).build();
        this.tokens = tokens;
    }

    public JsonNode aggregate(UUID sourceId, String ownerId, Object request) {
        try {
            return client.post()
                    .uri(b -> b.path("/internal/sources/{id}/aggregate").queryParam("owner", ownerId).build(sourceId))
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.get())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (HttpClientErrorException e) {
            // Problems with the chart or its data (still processing, missing, a column was removed):
            // pass on the reason, which is written for users.
            HttpStatusCode status = e.getStatusCode();
            String detail = detail(e);
            if (status.value() == 401 || status.value() == 403) {
                log.error("The analytics service refused this service's token: {}", status);
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "This chart cannot be loaded right now.");
            }
            throw new ResponseStatusException(status, detail != null ? detail : "This chart cannot be shown.");
        } catch (RestClientException e) {
            log.warn("Analytics service unreachable: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "The chart data is not available right now. Please try again shortly.");
        }
    }

    private static String detail(HttpClientErrorException e) {
        try {
            JsonNode body = e.getResponseBodyAs(JsonNode.class);
            return body == null ? null : body.path("detail").asString(null);
        } catch (RuntimeException ignored) {
            return null;
        }
    }
}
