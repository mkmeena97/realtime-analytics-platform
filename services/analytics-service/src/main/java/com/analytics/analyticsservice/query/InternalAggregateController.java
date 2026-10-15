package com.analytics.analyticsservice.query;

import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * For other services only (SERVICE role): chart data on an owner's behalf, used to draw a
 * dashboard the owner shared. The calling service has already checked that the viewer may see
 * this chart. Not routed by the API Gateway.
 */
@RestController
@RequestMapping("/internal/sources/{id}")
@PreAuthorize("hasRole('SERVICE')")
public class InternalAggregateController {

    private final ReadySources sources;
    private final AggregateController aggregates;

    public InternalAggregateController(ReadySources sources, AggregateController aggregates) {
        this.sources = sources;
        this.aggregates = aggregates;
    }

    @PostMapping("/aggregate")
    public AggregateController.AggregateResponse aggregate(@PathVariable UUID id, @RequestParam("owner") String ownerId,
                                                           @Valid @RequestBody AggregateRequest request,
                                                           @AuthenticationPrincipal Jwt jwt) {
        return aggregates.aggregate(sources.resolveForOwner(id, ownerId, jwt), request);
    }
}
