package com.analytics.analyticsservice.source;

import com.analytics.common.web.NotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

/**
 * Looks up a data source in the data source service, calling it with the user's own access token.
 * Ownership is therefore decided in one place: another user's source answers 404 here too.
 */
@Component
public class DataSourceClient {

    private static final Logger log = LoggerFactory.getLogger(DataSourceClient.class);

    private final RestClient client;

    public DataSourceClient(@Qualifier("dataSourceRestClient") RestClient client) {
        this.client = client;
    }

    public SourceInfo get(UUID sourceId, String accessToken) {
        try {
            SourceInfo info = client.get()
                    .uri("/datasources/{id}", sourceId)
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
