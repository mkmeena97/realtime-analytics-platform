package com.analytics.dashboard.chart;

import com.analytics.common.security.CurrentUser;
import com.analytics.dashboard.chart.ChartDtos.ChartRequest;
import com.analytics.dashboard.chart.ChartDtos.ChartResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Saved charts of the signed-in user. Like data sources, another user's chart answers 404.
 * Viewers can read; Analysts and Admins can create, change and delete.
 */
@RestController
@RequestMapping("/charts")
public class ChartController {

    private static final String CAN_EDIT = "hasAnyRole('ADMIN', 'ANALYST')";

    private final ChartService service;

    public ChartController(ChartService service) {
        this.service = service;
    }

    @GetMapping
    public List<ChartResponse> list(@RequestParam(required = false) UUID dataSourceId, @AuthenticationPrincipal Jwt jwt) {
        return service.list(CurrentUser.from(jwt).id(), dataSourceId);
    }

    @GetMapping("/{id}")
    public ChartResponse get(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return service.get(CurrentUser.from(jwt).id(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CAN_EDIT)
    public ChartResponse create(@Valid @RequestBody ChartRequest request, @AuthenticationPrincipal Jwt jwt) {
        return service.create(CurrentUser.from(jwt).id(), jwt.getTokenValue(), request);
    }

    @PutMapping("/{id}")
    @PreAuthorize(CAN_EDIT)
    public ChartResponse update(@PathVariable UUID id, @Valid @RequestBody ChartRequest request,
                                @AuthenticationPrincipal Jwt jwt) {
        return service.update(CurrentUser.from(jwt).id(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(CAN_EDIT)
    public void delete(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        service.delete(CurrentUser.from(jwt).id(), id);
    }

    /** Two saves of the same chart at the same moment: the second one is refused. */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ProblemDetail concurrentEdit() {
        return ChartService.staleVersion().getBody();
    }
}
