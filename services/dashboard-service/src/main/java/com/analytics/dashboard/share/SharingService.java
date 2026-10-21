package com.analytics.dashboard.share;

import com.analytics.common.web.NotFoundException;
import com.analytics.dashboard.board.Dashboard;
import com.analytics.dashboard.board.DashboardDtos.DashboardResponse;
import com.analytics.dashboard.board.DashboardRepository;
import com.analytics.dashboard.board.DashboardService;
import com.analytics.dashboard.board.Widget;
import com.analytics.dashboard.chart.Chart;
import com.analytics.dashboard.chart.ChartRepository;
import com.analytics.dashboard.share.ShareDtos.ShareResponse;
import com.analytics.dashboard.share.ShareDtos.SharedDashboardSummary;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Sharing dashboards, view only. A recipient sees the dashboard and the data of its charts, nothing
 * else: not the data sources, not other charts, and they cannot change anything. Every request
 * checks the share again, so removing a share takes effect immediately.
 */
@Service
public class SharingService {

    static final int MAX_SHARES_PER_DASHBOARD = 50;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final DashboardRepository dashboards;
    private final DashboardShareRepository shares;
    private final ChartRepository charts;
    private final DashboardService dashboardService;
    private final KeycloakUsers users;
    private final AnalyticsClient analytics;

    public SharingService(DashboardRepository dashboards, DashboardShareRepository shares, ChartRepository charts,
                          DashboardService dashboardService, KeycloakUsers users, AnalyticsClient analytics) {
        this.dashboards = dashboards;
        this.shares = shares;
        this.charts = charts;
        this.dashboardService = dashboardService;
        this.users = users;
        this.analytics = analytics;
    }

    // ---------- The owner ----------

    @Transactional(readOnly = true)
    public List<ShareResponse> sharesOf(String ownerId, UUID dashboardId) {
        owned(ownerId, dashboardId);
        return shares.findAllByIdDashboardIdOrderByCreatedAt(dashboardId).stream().map(SharingService::toResponse).toList();
    }

    @Transactional
    public ShareResponse share(String ownerId, String ownerName, UUID dashboardId, String email) {
        owned(ownerId, dashboardId);
        String address = email.strip().toLowerCase(Locale.ROOT);
        KeycloakUsers.User user = users.findByEmail(address).orElseThrow(() -> new ResponseStatusException(
                HttpStatus.UNPROCESSABLE_ENTITY, "No user with this email address. Ask an Admin to invite them first."));
        if (user.id().equals(ownerId)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "This is your own dashboard.");
        }
        return shares.findByIdDashboardIdAndIdRecipientId(dashboardId, user.id())
                .map(SharingService::toResponse)
                .orElseGet(() -> {
                    if (shares.countByIdDashboardId(dashboardId) >= MAX_SHARES_PER_DASHBOARD) {
                        throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                                "A dashboard can be shared with at most " + MAX_SHARES_PER_DASHBOARD + " people.");
                    }
                    return toResponse(shares.save(new DashboardShare(dashboardId, user.id(), address,
                            user.displayName(), ownerName)));
                });
    }

    @Transactional
    public void unshare(String ownerId, UUID dashboardId, String recipientId) {
        owned(ownerId, dashboardId);
        shares.findByIdDashboardIdAndIdRecipientId(dashboardId, recipientId).ifPresent(shares::delete);
    }

    // ---------- The recipient ----------

    @Transactional(readOnly = true)
    public List<SharedDashboardSummary> sharedWith(String recipientId) {
        List<DashboardShare> mine = shares.findAllByIdRecipientId(recipientId);
        Map<UUID, Dashboard> byId = dashboards.findAllById(mine.stream().map(DashboardShare::getDashboardId).toList())
                .stream().collect(Collectors.toMap(Dashboard::getId, Function.identity()));
        return mine.stream()
                .filter(s -> byId.containsKey(s.getDashboardId()))
                .map(s -> {
                    Dashboard d = byId.get(s.getDashboardId());
                    return new SharedDashboardSummary(d.getId(), d.getName(), d.getDescription(), d.getWidgets().size(),
                            s.getSharedByName(), s.getCreatedAt(), d.getUpdatedAt());
                })
                .sorted(Comparator.comparing(SharedDashboardSummary::updatedAt).reversed())
                .toList();
    }

    @Transactional(readOnly = true)
    public DashboardResponse sharedDashboard(String recipientId, UUID dashboardId) {
        return dashboardService.toResponse(sharedWithRecipient(recipientId, dashboardId));
    }

    /** The data of one chart on a shared dashboard, loaded on the owner's behalf. */
    public JsonNode widgetData(String recipientId, UUID dashboardId, UUID widgetId, List<JsonNode> drillPath) {
        Chart chart = chartOfWidget(recipientId, dashboardId, widgetId);
        JsonNode request = Drill.apply(JSON.readTree(chart.getConfig()), drillPath);
        return analytics.aggregate(chart.getDataSourceId(), chart.getOwnerId(), request);
    }

    /** Works outside a transaction too: the dashboard is loaded together with its widgets. */
    Chart chartOfWidget(String recipientId, UUID dashboardId, UUID widgetId) {
        Dashboard dashboard = sharedWithRecipient(recipientId, dashboardId);
        UUID chartId = dashboard.getWidgets().stream()
                .filter(w -> w.getId().equals(widgetId))
                .map(Widget::getChartId)
                .findFirst()
                .orElseThrow(() -> new NotFoundException("Chart not found."));
        return charts.findByIdAndOwnerId(chartId, dashboard.getOwnerId())
                .orElseThrow(() -> new NotFoundException("Chart not found."));
    }

    // ---------- Other services ----------

    @Transactional(readOnly = true)
    public List<String> viewersOfSource(UUID sourceId) {
        return shares.findViewersOfSource(sourceId);
    }

    /** A dashboard as someone may see it: their own, or shared with them (then shown with the owner's data). */
    public record Viewable(String ownerId, boolean shared, DashboardResponse dashboard) {
    }

    @Transactional(readOnly = true)
    public Viewable viewable(String userId, UUID dashboardId) {
        java.util.Optional<Dashboard> own = dashboards.findByIdAndOwnerId(dashboardId, userId);
        Dashboard dashboard = own.orElseGet(() -> sharedWithRecipient(userId, dashboardId));
        return new Viewable(dashboard.getOwnerId(), own.isEmpty(), dashboardService.toResponse(dashboard));
    }

    private Dashboard sharedWithRecipient(String recipientId, UUID dashboardId) {
        shares.findByIdDashboardIdAndIdRecipientId(dashboardId, recipientId)
                .orElseThrow(() -> new NotFoundException("Dashboard not found."));
        return dashboards.findWithWidgetsById(dashboardId).orElseThrow(() -> new NotFoundException("Dashboard not found."));
    }

    private void owned(String ownerId, UUID dashboardId) {
        dashboards.findByIdAndOwnerId(dashboardId, ownerId).orElseThrow(() -> new NotFoundException("Dashboard not found."));
    }

    private static ShareResponse toResponse(DashboardShare s) {
        return new ShareResponse(s.getRecipientId(), s.getRecipientEmail(), s.getRecipientName(), s.getCreatedAt());
    }
}
