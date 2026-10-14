package com.analytics.dashboard.board;

import com.analytics.common.security.CurrentUser;
import com.analytics.dashboard.board.DashboardDtos.DashboardRequest;
import com.analytics.dashboard.board.DashboardDtos.DashboardResponse;
import com.analytics.dashboard.board.DashboardDtos.DashboardSummary;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Dashboards of the signed-in user. Another user's dashboard answers 404. Viewers can open
 * dashboards; Analysts and Admins can create, arrange and delete them.
 */
@RestController
@RequestMapping("/dashboards")
public class DashboardController {

    private static final String CAN_EDIT = "hasAnyRole('ADMIN', 'ANALYST')";

    private final DashboardService service;

    public DashboardController(DashboardService service) {
        this.service = service;
    }

    @GetMapping
    public List<DashboardSummary> list(@AuthenticationPrincipal Jwt jwt) {
        return service.list(CurrentUser.from(jwt).id());
    }

    @GetMapping("/{id}")
    public DashboardResponse get(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return service.get(CurrentUser.from(jwt).id(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CAN_EDIT)
    public DashboardResponse create(@Valid @RequestBody DashboardRequest request, @AuthenticationPrincipal Jwt jwt) {
        return service.create(CurrentUser.from(jwt).id(), request);
    }

    @PutMapping("/{id}")
    @PreAuthorize(CAN_EDIT)
    public DashboardResponse update(@PathVariable UUID id, @Valid @RequestBody DashboardRequest request,
                                    @AuthenticationPrincipal Jwt jwt) {
        return service.update(CurrentUser.from(jwt).id(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(CAN_EDIT)
    public void delete(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        service.delete(CurrentUser.from(jwt).id(), id);
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ProblemDetail concurrentEdit() {
        return DashboardService.staleVersion().getBody();
    }
}
