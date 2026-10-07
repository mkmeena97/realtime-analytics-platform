package com.analytics.datasource.api;

import com.analytics.common.security.CurrentUser;
import com.analytics.datasource.source.DataSourceController.DataSourceResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.UUID;

/**
 * REST APIs as data sources. Analysts and Admins connect and edit them; the connection settings
 * (never the secret) can be read back for editing.
 */
@RestController
@RequestMapping("/datasources")
@PreAuthorize("hasAnyRole('ADMIN', 'ANALYST')")
public class ApiSourceController {

    private final ApiSourceService service;

    public ApiSourceController(ApiSourceService service) {
        this.service = service;
    }

    /**
     * Calls the API once and returns the detected columns and the first rows. Nothing is saved.
     *
     * @param sourceId when editing: use this source's stored secret if none is entered
     */
    @PostMapping("/api/test")
    public ApiPreview test(@Valid @RequestBody ApiConnectionRequest request,
                           @RequestParam(name = "sourceId", required = false) UUID sourceId,
                           @AuthenticationPrincipal Jwt jwt) throws IOException {
        return service.test(CurrentUser.from(jwt).id(), request, sourceId);
    }

    /** Connects an API. Responds 202 at once; the first fetch runs within seconds. */
    @PostMapping("/api")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public DataSourceResponse create(@Valid @RequestBody ApiConnectionRequest request, @AuthenticationPrincipal Jwt jwt) {
        return DataSourceResponse.summary(service.create(CurrentUser.from(jwt).id(), request));
    }

    @GetMapping("/{id}/api")
    public ApiConnectionResponse connection(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return service.connection(CurrentUser.from(jwt).id(), id);
    }

    @PutMapping("/{id}/api")
    public DataSourceResponse update(@PathVariable UUID id, @Valid @RequestBody ApiConnectionRequest request,
                                     @AuthenticationPrincipal Jwt jwt) {
        return DataSourceResponse.summary(service.update(CurrentUser.from(jwt).id(), id, request));
    }

    /** Fetches the API again within a few seconds, without waiting for the schedule. */
    @PostMapping("/{id}/refresh")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public DataSourceResponse refresh(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return DataSourceResponse.summary(service.requestRefresh(CurrentUser.from(jwt).id(), id));
    }
}
