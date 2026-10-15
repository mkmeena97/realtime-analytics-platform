package com.analytics.datasource.source;

import com.analytics.datasource.source.DataSourceController.DataSourceResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * For other services only (tokens with the SERVICE role, never a person's): look up a source on
 * its owner's behalf, e.g. to draw a dashboard the owner shared. Not routed by the API Gateway.
 * The source must belong to the given owner, otherwise 404.
 */
@RestController
@RequestMapping("/internal/datasources")
@PreAuthorize("hasRole('SERVICE')")
public class InternalDataSourceController {

    private final DataSourceService service;

    public InternalDataSourceController(DataSourceService service) {
        this.service = service;
    }

    @GetMapping("/{id}")
    public DataSourceResponse get(@PathVariable UUID id, @RequestParam("owner") String ownerId) {
        return DataSourceResponse.detail(service.getWithColumns(ownerId, id));
    }
}
