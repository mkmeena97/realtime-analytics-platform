package com.analytics.common.datasource;

import com.analytics.common.web.NotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

/**
 * Looks up a data source in the data source service, calling it with the user's own access token.
 * Ownership is therefore decided in one place: another user's source answers 404 in every service.
 * Created by {@link DataSourceClientAutoConfiguration}.
 */
public class DataSourceClient {

    private static final Logger log = LoggerFactory.getLogger(DataSourceClient.class);

    private final RestClient client;

    public DataSourceClient(RestClient client) {
        this.client = client;
    }

    public SourceInfo get(UUID sourceId, String accessToken) {
        return fetch(client.get().uri("/datasources/{id}", sourceId), accessToken);
    }

    /**
     * Service-to-service lookup on an owner's behalf (for example, a dashboard shared with someone
     * else). Needs a service token with the SERVICE role; the source must belong to {@code ownerId}.
     */
    public SourceInfo getForOwner(UUID sourceId, String ownerId, String serviceToken) {
        return fetch(client.get().uri(b -> b.path("/internal/datasources/{id}").queryParam("owner", ownerId).build(sourceId)),
                serviceToken);
    }

    /** The user's data sources, without their columns (use {@link #get} for those). */
    public java.util.List<SourceInfo> list(String accessToken) {
        try {
            SourceInfo[] sources = client.get().uri("/datasources")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(SourceInfo[].class);
            return sources == null ? java.util.List.of() : java.util.List.of(sources);
        } catch (RestClientException e) {
            log.warn("Data source service unreachable: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "The data source service is not reachable right now. Please try again shortly.");
        }
    }

    private SourceInfo fetch(RestClient.RequestHeadersSpec<?> request, String accessToken) {
        try {
            SourceInfo info = request
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(SourceInfo.class);
            if (info == null) {
                throw new NotFoundException("Data source not found.");
            }
            return info;
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode().value() == 404) {
                throw new NotFoundException("Data source not found.");
            }
            log.warn("Data source service refused a metadata request: {}", e.getStatusCode());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The data source could not be checked.");
        } catch (RestClientException e) {
            log.warn("Data source service unreachable: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "The data source service is not reachable right now. Please try again shortly.");
        }
    }
}
