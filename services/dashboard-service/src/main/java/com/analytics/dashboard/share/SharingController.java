package com.analytics.dashboard.share;

import com.analytics.common.security.CurrentUser;
import com.analytics.dashboard.board.DashboardDtos.DashboardResponse;
import com.analytics.dashboard.share.ShareDtos.ShareRequest;
import com.analytics.dashboard.share.ShareDtos.ShareResponse;
import com.analytics.dashboard.share.ShareDtos.SharedDashboardSummary;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.UUID;

/**
 * Sharing. Owners (Analysts, Admins) manage who a dashboard is shared with; anyone signed in can
 * open dashboards shared with them, view only.
 */
@RestController
public class SharingController {

    private static final String CAN_EDIT = "hasAnyRole('ADMIN', 'ANALYST')";

    private final SharingService service;

    public SharingController(SharingService service) {
        this.service = service;
    }

    @GetMapping("/dashboards/{id}/shares")
    @PreAuthorize(CAN_EDIT)
    public List<ShareResponse> shares(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return service.sharesOf(CurrentUser.from(jwt).id(), id);
    }

    @PostMapping("/dashboards/{id}/shares")
    @PreAuthorize(CAN_EDIT)
    public ShareResponse share(@PathVariable UUID id, @Valid @RequestBody ShareRequest request, @AuthenticationPrincipal Jwt jwt) {
        String ownerName = jwt.getClaimAsString("name") != null ? jwt.getClaimAsString("name") : CurrentUser.from(jwt).email();
        return service.share(CurrentUser.from(jwt).id(), ownerName, id, request.email());
    }

    @DeleteMapping("/dashboards/{id}/shares/{recipientId}")
    @PreAuthorize(CAN_EDIT)
    @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.NO_CONTENT)
    public void unshare(@PathVariable UUID id, @PathVariable String recipientId, @AuthenticationPrincipal Jwt jwt) {
        service.unshare(CurrentUser.from(jwt).id(), id, recipientId);
    }

    @GetMapping("/dashboards/shared")
    public List<SharedDashboardSummary> sharedWithMe(@AuthenticationPrincipal Jwt jwt) {
        return service.sharedWith(CurrentUser.from(jwt).id());
    }

    @GetMapping("/dashboards/shared/{id}")
    public DashboardResponse sharedDashboard(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return service.sharedDashboard(CurrentUser.from(jwt).id(), id);
    }

    /** The groups clicked so far, one per drill-down level, outermost first. */
    public record DrillPath(@Size(max = Drill.MAX_DEPTH) List<JsonNode> path) {
    }

    /** A chart's data; with a drill path, the detail of the clicked groups (following the chart's own path only). */
    @PostMapping("/dashboards/shared/{id}/widgets/{widgetId}/data")
    public JsonNode widgetData(@PathVariable UUID id, @PathVariable UUID widgetId,
                               @Valid @RequestBody(required = false) DrillPath drill, @AuthenticationPrincipal Jwt jwt) {
        return service.widgetData(CurrentUser.from(jwt).id(), id, widgetId, drill == null ? List.of() : drill.path());
    }

    /** For the realtime service (SERVICE role): who may see a source's data through a shared dashboard. */
    @GetMapping("/internal/sources/{sourceId}/viewers")
    @PreAuthorize("hasRole('SERVICE')")
    public List<String> viewers(@PathVariable UUID sourceId) {
        return service.viewersOfSource(sourceId);
    }
}
