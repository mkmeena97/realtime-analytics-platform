package com.analytics.dashboard.starter;

import com.analytics.common.datasource.DataSourceClient;
import com.analytics.common.datasource.SourceInfo;
import com.analytics.common.web.NotFoundException;
import com.analytics.dashboard.board.Dashboard;
import com.analytics.dashboard.board.DashboardRepository;
import com.analytics.dashboard.board.Widget;
import com.analytics.dashboard.chart.Chart;
import com.analytics.dashboard.chart.ChartRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Gives every ready data source an overview dashboard with starter charts, once. The charts and the
 * dashboard are ordinary ones: the user can change or delete them, and a deleted overview is not
 * created again.
 */
@Service
public class StarterService {

    private static final Logger log = LoggerFactory.getLogger(StarterService.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final DataSourceClient dataSources;
    private final StarterDashboardRepository starters;
    private final ChartRepository charts;
    private final DashboardRepository dashboards;
    private final TransactionTemplate tx;
    private final int maxCharts;
    private final int maxDashboards;

    public StarterService(DataSourceClient dataSources, StarterDashboardRepository starters, ChartRepository charts,
                          DashboardRepository dashboards, TransactionTemplate tx,
                          @Value("${app.charts.max-per-user:500}") int maxCharts,
                          @Value("${app.dashboards.max-per-user:200}") int maxDashboards) {
        this.dataSources = dataSources;
        this.starters = starters;
        this.charts = charts;
        this.dashboards = dashboards;
        this.tx = tx;
        this.maxCharts = maxCharts;
        this.maxDashboards = maxDashboards;
    }

    /** Which overview belongs to which data source; {@code dashboardId} is null once the user deleted it. */
    public record StarterResponse(UUID dataSourceId, UUID dashboardId) {
    }

    /** Creates the overviews still missing for the user's ready data sources, then lists them all. */
    public List<StarterResponse> ensure(String ownerId, String accessToken) {
        Set<UUID> done = starters.findAllByIdOwnerId(ownerId).stream()
                .map(StarterDashboard::getDataSourceId).collect(Collectors.toSet());
        for (SourceInfo summary : dataSources.list(accessToken)) {
            if (!summary.isReady() || done.contains(summary.id())) {
                continue;
            }
            try {
                create(ownerId, dataSources.get(summary.id(), accessToken));
            } catch (DataIntegrityViolationException e) {
                // Created at the same moment by another request (another tab): nothing to do.
            } catch (NotFoundException e) {
                // Deleted meanwhile.
            }
        }
        return starters.findAllByIdOwnerId(ownerId).stream()
                .map(s -> new StarterResponse(s.getDataSourceId(),
                        s.getDashboardId() != null && dashboards.existsById(s.getDashboardId()) ? s.getDashboardId() : null))
                .toList();
    }

    private void create(String ownerId, SourceInfo source) {
        List<StarterCharts.Planned> plan = StarterCharts.plan(source);
        tx.executeWithoutResult(status -> {
            if (charts.countByOwnerId(ownerId) + plan.size() > maxCharts || dashboards.countByOwnerId(ownerId) >= maxDashboards) {
                log.info("Skipping the overview for data source {}: chart or dashboard limit reached", source.id());
                starters.saveAndFlush(new StarterDashboard(ownerId, source.id(), null));
                return;
            }
            List<Widget> widgets = new ArrayList<>();
            for (StarterCharts.Planned p : plan) {
                Chart chart = charts.save(new Chart(ownerId, source.id(), p.name(), p.type(), JSON.writeValueAsString(p.config())));
                widgets.add(new Widget(UUID.randomUUID(), chart.getId(), p.x(), p.y(), p.w(), p.h()));
            }
            String name = trim(source.name() + " overview");
            Dashboard dashboard = dashboards.save(new Dashboard(ownerId, name,
                    "Created automatically from " + trim(source.name()) + ". Change or remove anything you like.", widgets));
            starters.saveAndFlush(new StarterDashboard(ownerId, source.id(), dashboard.getId()));
        });
        log.info("Created an overview dashboard for data source {}", source.id());
    }

    /** When a data source is deleted, its overview goes too (its charts are already gone). */
    public void sourceDeleted(String ownerId, UUID dataSourceId) {
        tx.executeWithoutResult(status -> starters.findByIdOwnerIdAndIdDataSourceId(ownerId, dataSourceId).ifPresent(s -> {
            if (s.getDashboardId() != null) {
                dashboards.findByIdAndOwnerId(s.getDashboardId(), ownerId).ifPresent(dashboards::delete);
            }
            starters.delete(s);
        }));
    }

    private static String trim(String text) {
        return text.length() > 200 ? text.substring(0, 200) : text;
    }
}
