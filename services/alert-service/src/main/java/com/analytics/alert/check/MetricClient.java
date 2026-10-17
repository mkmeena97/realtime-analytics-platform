package com.analytics.alert.check;

import com.analytics.alert.rule.AlertRule;
import com.analytics.common.service.ServiceTokens;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.time.Duration;

/**
 * Computes a rule's number with the analytics service, on the owner's behalf, using this service's
 * own login (alerts are checked when nobody is signed in).
 */
@Component
public class MetricClient {

    private static final Logger log = LoggerFactory.getLogger(MetricClient.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final RestClient client;
    private final ServiceTokens tokens;

    public MetricClient(RestClient.Builder builder, ServiceTokens tokens, @Value("${app.analytics-service.url}") String url) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(2));
        requestFactory.setReadTimeout(Duration.ofSeconds(30));
        this.client = builder.baseUrl(url).requestFactory(requestFactory).build();
        this.tokens = tokens;
    }

    /** A problem the user can fix (the column was removed, the source failed), with a readable reason. */
    public static class MetricException extends RuntimeException {
        private final boolean userFixable;

        public MetricException(String message, boolean userFixable) {
            super(message);
            this.userFixable = userFixable;
        }

        public boolean isUserFixable() {
            return userFixable;
        }
    }

    /** The number now, or null when there is no data to compute it from (e.g. every row filtered out). */
    public Double value(AlertRule rule) {
        return value(rule.getOwnerId(), rule.getDataSourceId(), rule.getMeasureColumn(), rule.getAggregation(), rule.getFilters());
    }

    public Double value(String ownerId, java.util.UUID sourceId, String column, AlertRule.Aggregation aggregation, String filtersJson) {
        ObjectNode body = JSON.createObjectNode();
        ArrayNode measures = body.putArray("measures");
        ObjectNode measure = measures.addObject();
        if (column != null) {
            measure.put("column", column);
        }
        measure.put("aggregation", aggregation.name());
        body.set("filters", JSON.readTree(filtersJson));
        try {
            JsonNode result = client.post()
                    .uri(b -> b.path("/internal/sources/{id}/aggregate").queryParam("owner", ownerId).build(sourceId))
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.get())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
            JsonNode cell = result == null ? null : result.path("rows").path(0).path(0);
            return cell == null || !cell.isNumber() ? null : cell.asDouble();
        } catch (HttpClientErrorException e) {
            String detail = null;
            try {
                JsonNode problem = e.getResponseBodyAs(JsonNode.class);
                detail = problem == null ? null : problem.path("detail").asString(null);
            } catch (RuntimeException ignored) {
                // no readable reason
            }
            if (e.getStatusCode().value() == 401 || e.getStatusCode().value() == 403) {
                log.error("The analytics service refused this service's token: {}", e.getStatusCode());
                throw new MetricException("The number could not be checked right now.", false);
            }
            throw new MetricException(detail != null ? detail : "The number could not be computed from this data source.", true);
        } catch (RestClientException e) {
            log.warn("Analytics service unreachable: {}", e.getMessage());
            throw new MetricException("The analytics service is not reachable right now; the alert will be checked again.", false);
        }
    }
}
