package com.analytics.dashboard.board;

import com.analytics.dashboard.board.DashboardDtos.DashboardResponse;
import com.analytics.dashboard.share.SharingService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * For other services only (SERVICE role): an owner's dashboard with its charts, used to email a
 * scheduled report when nobody is signed in. Another owner's dashboard answers 404. Not routed by
 * the API Gateway.
 */
@RestController
@PreAuthorize("hasRole('SERVICE')")
public class InternalDashboardController {

    private final DashboardService service;
    private final SharingService sharing;

    public InternalDashboardController(DashboardService service, SharingService sharing) {
        this.service = service;
        this.sharing = sharing;
    }

    @GetMapping("/internal/dashboards/{id}")
    public DashboardResponse dashboard(@PathVariable UUID id, @RequestParam("owner") String ownerId) {
        return service.get(ownerId, id);
    }

    /** A dashboard the user owns or that was shared with them, with whose data it shows; otherwise 404. */
    @GetMapping("/internal/dashboards/{id}/viewable")
    public SharingService.Viewable viewable(@PathVariable UUID id, @RequestParam("user") String userId) {
        return sharing.viewable(userId, id);
    }
}
