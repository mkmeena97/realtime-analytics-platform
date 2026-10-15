package com.analytics.dashboard.board;

import com.analytics.common.web.NotFoundException;
import com.analytics.dashboard.board.DashboardDtos.DashboardRequest;
import com.analytics.dashboard.board.DashboardDtos.DashboardResponse;
import com.analytics.dashboard.board.DashboardDtos.DashboardSummary;
import com.analytics.dashboard.board.DashboardDtos.WidgetRequest;
import com.analytics.dashboard.board.DashboardDtos.WidgetResponse;
import com.analytics.dashboard.chart.ChartRepository;
import com.analytics.dashboard.chart.ChartService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class DashboardService {

    private final DashboardRepository dashboards;
    private final ChartRepository charts;
    private final int maxPerUser;

    public DashboardService(DashboardRepository dashboards, ChartRepository charts,
                            @Value("${app.dashboards.max-per-user:200}") int maxPerUser) {
        this.dashboards = dashboards;
        this.charts = charts;
        this.maxPerUser = maxPerUser;
    }

    @Transactional(readOnly = true)
    public List<DashboardSummary> list(String ownerId) {
        return dashboards.findAllByOwnerIdOrderByUpdatedAtDesc(ownerId).stream()
                .map(d -> new DashboardSummary(d.getId(), d.getName(), d.getDescription(), d.getWidgets().size(),
                        d.getCreatedAt(), d.getUpdatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public DashboardResponse get(String ownerId, UUID id) {
        return toResponse(owned(ownerId, id));
    }

    @Transactional
    public DashboardResponse create(String ownerId, DashboardRequest request) {
        if (dashboards.countByOwnerId(ownerId) >= maxPerUser) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "You have reached the limit of " + maxPerUser + " dashboards. Delete some to create new ones.");
        }
        Dashboard dashboard = new Dashboard(ownerId, request.name().strip(), description(request),
                widgets(ownerId, request.widgets()));
        return toResponse(dashboards.saveAndFlush(dashboard));
    }

    @Transactional
    public DashboardResponse update(String ownerId, UUID id, DashboardRequest request) {
        Dashboard dashboard = owned(ownerId, id);
        if (request.version() != null && request.version() != dashboard.getVersion()) {
            throw staleVersion();
        }
        dashboard.update(request.name().strip(), description(request), widgets(ownerId, request.widgets()));
        return toResponse(dashboards.saveAndFlush(dashboard));
    }

    @Transactional
    public void delete(String ownerId, UUID id) {
        dashboards.delete(owned(ownerId, id));
    }

    static ResponseStatusException staleVersion() {
        return new ResponseStatusException(HttpStatus.CONFLICT,
                "This dashboard was changed somewhere else. Reload it and make your changes again.");
    }

    /** Checks the layout and that every chart belongs to the user. New widgets get an id. */
    private List<Widget> widgets(String ownerId, List<WidgetRequest> requested) {
        Set<UUID> widgetIds = new HashSet<>();
        Set<UUID> chartIds = new HashSet<>();
        List<Widget> result = requested.stream().map(w -> {
            if (w.x() + w.w() > DashboardDtos.COLUMNS) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A chart does not fit inside the 12 grid columns.");
            }
            UUID widgetId = w.id() == null ? UUID.randomUUID() : w.id();
            if (!widgetIds.add(widgetId)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Two widgets have the same id.");
            }
            chartIds.add(w.chartId());
            return new Widget(widgetId, w.chartId(), w.x(), w.y(), w.w(), w.h());
        }).toList();
        if (!chartIds.isEmpty() && charts.findAllByOwnerIdAndIdIn(ownerId, chartIds).size() != chartIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "One of the charts was not found. It may have been deleted.");
        }
        return result;
    }

    private static String description(DashboardRequest request) {
        return request.description() == null || request.description().isBlank() ? null : request.description().strip();
    }

    private Dashboard owned(String ownerId, UUID id) {
        return dashboards.findByIdAndOwnerId(id, ownerId).orElseThrow(() -> new NotFoundException("Dashboard not found."));
    }

    /** A dashboard with its widgets and their charts. */
    @Transactional(readOnly = true)
    public DashboardResponse toResponse(Dashboard d) {
        List<Widget> widgets = d.getWidgets();
        Set<UUID> chartIds = new HashSet<>();
        widgets.forEach(w -> chartIds.add(w.getChartId()));
        var chartList = chartIds.isEmpty() ? List.<com.analytics.dashboard.chart.Chart>of()
                : charts.findAllByOwnerIdAndIdIn(d.getOwnerId(), chartIds);
        return new DashboardResponse(d.getId(), d.getName(), d.getDescription(),
                widgets.stream().map(w -> new WidgetResponse(w.getId(), w.getChartId(), w.getX(), w.getY(), w.getW(), w.getH()))
                        .toList(),
                chartList.stream().map(ChartService::toResponse).toList(),
                d.getCreatedAt(), d.getUpdatedAt(), d.getVersion());
    }
}
