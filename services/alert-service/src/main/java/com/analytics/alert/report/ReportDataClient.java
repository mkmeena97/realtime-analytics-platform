package com.analytics.alert.report;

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

import java.time.Duration;
import java.util.UUID;

/**
 * Loads what a report shows, on the owner's behalf, with this service's own login (reports are sent
 * when nobody is signed in): the dashboard from the dashboard service and each chart's data from the
 * analytics service.
 */
@Component
public class ReportDataClient {

    private static final Logger log = LoggerFactory.getLogger(ReportDataClient.class);

    private final RestClient dashboards;
    private final RestClient analytics;
    private final ServiceTokens tokens;

    public ReportDataClient(RestClient.Builder builder, ServiceTokens tokens,
                            @Value("${app.dashboard-service.url}") String dashboardUrl,
                            @Value("${app.analytics-service.url}") String analyticsUrl) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(2));
        requestFactory.setReadTimeout(Duration.ofSeconds(30));
        this.dashboards = builder.clone().baseUrl(dashboardUrl).requestFactory(requestFactory).build();
        this.analytics = builder.clone().baseUrl(analyticsUrl).requestFactory(requestFactory).build();
        this.tokens = tokens;
    }

    /** Why a report or one of its charts could not be loaded. */
    public static class ReportDataException extends RuntimeException {

        public enum Kind { NOT_FOUND, USER_FIXABLE, UNAVAILABLE }

        private final Kind kind;

        public ReportDataException(String message, Kind kind) {
            super(message);
            this.kind = kind;
        }

        public Kind kind() {
            return kind;
        }
    }

    /** The dashboard with its widgets and charts (the dashboard service's DashboardResponse). */
    public JsonNode dashboard(String ownerId, UUID dashboardId) {
        try {
            return dashboards.get()
                    .uri(b -> b.path("/internal/dashboards/{id}").queryParam("owner", ownerId).build(dashboardId))
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.get())
                    .retrieve()
                    .body(JsonNode.class);
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode().value() == 404) {
                throw new ReportDataException("The dashboard was not found.", ReportDataException.Kind.NOT_FOUND);
            }
            log.error("The dashboard service refused a report request: {}", e.getStatusCode());
            throw new ReportDataException("The dashboard could not be loaded right now.", ReportDataException.Kind.UNAVAILABLE);
        } catch (RestClientException e) {
            log.warn("Dashboard service unreachable: {}", e.getMessage());
            throw new ReportDataException("The dashboard service is not reachable right now.", ReportDataException.Kind.UNAVAILABLE);
        }
    }

    /**
     * A dashboard the user owns or that was shared with them: {ownerId, shared, dashboard}. The charts
     * are then loaded as the owner, the same way the dashboard page shows them.
     */
    public JsonNode viewable(String userId, UUID dashboardId) {
        try {
            return dashboards.get()
                    .uri(b -> b.path("/internal/dashboards/{id}/viewable").queryParam("user", userId).build(dashboardId))
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.get())
                    .retrieve()
                    .body(JsonNode.class);
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode().value() == 404) {
                throw new ReportDataException("The dashboard was not found.", ReportDataException.Kind.NOT_FOUND);
            }
            log.error("The dashboard service refused an export request: {}", e.getStatusCode());
            throw new ReportDataException("The dashboard could not be loaded right now.", ReportDataException.Kind.UNAVAILABLE);
        } catch (RestClientException e) {
            log.warn("Dashboard service unreachable: {}", e.getMessage());
            throw new ReportDataException("The dashboard service is not reachable right now.", ReportDataException.Kind.UNAVAILABLE);
        }
    }

    /** One chart's data (the analytics service's AggregateResponse). */
    public JsonNode chartData(String ownerId, UUID sourceId, JsonNode config) {
        try {
            return analytics.post()
                    .uri(b -> b.path("/internal/sources/{id}/aggregate").queryParam("owner", ownerId).build(sourceId))
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.get())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(config)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode().value() == 401 || e.getStatusCode().value() == 403) {
                log.error("The analytics service refused this service's token: {}", e.getStatusCode());
                throw new ReportDataException("The chart data could not be loaded right now.", ReportDataException.Kind.UNAVAILABLE);
            }
            String detail = null;
            try {
                JsonNode problem = e.getResponseBodyAs(JsonNode.class);
                detail = problem == null ? null : problem.path("detail").asString(null);
            } catch (RuntimeException ignored) {
                // no readable reason
            }
            throw new ReportDataException(detail != null ? detail : "This chart cannot be shown.",
                    ReportDataException.Kind.USER_FIXABLE);
        } catch (RestClientException e) {
            log.warn("Analytics service unreachable: {}", e.getMessage());
            throw new ReportDataException("The analytics service is not reachable right now.", ReportDataException.Kind.UNAVAILABLE);
        }
    }
}
