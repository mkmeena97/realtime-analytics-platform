package com.analytics.dashboard.chart;

import com.analytics.common.datasource.DataSourceClient;
import com.analytics.common.web.NotFoundException;
import com.analytics.dashboard.chart.ChartDtos.ChartRequest;
import com.analytics.dashboard.chart.ChartDtos.ChartResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.UUID;

@Service
public class ChartService {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ChartRepository charts;
    private final DataSourceClient dataSources;
    private final int maxPerUser;

    public ChartService(ChartRepository charts, DataSourceClient dataSources,
                        @Value("${app.charts.max-per-user:500}") int maxPerUser) {
        this.charts = charts;
        this.dataSources = dataSources;
        this.maxPerUser = maxPerUser;
    }

    @Transactional(readOnly = true)
    public List<ChartResponse> list(String ownerId, UUID dataSourceId) {
        List<Chart> found = dataSourceId == null
                ? charts.findAllByOwnerIdOrderByUpdatedAtDesc(ownerId)
                : charts.findAllByOwnerIdAndDataSourceIdOrderByUpdatedAtDesc(ownerId, dataSourceId);
        return found.stream().map(ChartService::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public ChartResponse get(String ownerId, UUID id) {
        return toResponse(owned(ownerId, id));
    }

    @Transactional
    public ChartResponse create(String ownerId, String accessToken, ChartRequest request) {
        checkShape(request.type(), request.config());
        if (charts.countByOwnerId(ownerId) >= maxPerUser) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "You have reached the limit of " + maxPerUser + " charts. Delete some to create new ones.");
        }
        requireSource(request.dataSourceId(), accessToken);
        Chart chart = new Chart(ownerId, request.dataSourceId(), request.name().strip(), request.type(),
                JSON.writeValueAsString(request.config()));
        return toResponse(charts.saveAndFlush(chart));
    }

    @Transactional
    public ChartResponse update(String ownerId, UUID id, ChartRequest request) {
        Chart chart = owned(ownerId, id);
        if (!chart.getDataSourceId().equals(request.dataSourceId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A chart's data source cannot be changed. Create a new chart instead.");
        }
        if (request.version() != null && request.version() != chart.getVersion()) {
            throw staleVersion();
        }
        checkShape(request.type(), request.config());
        chart.update(request.name().strip(), request.type(), JSON.writeValueAsString(request.config()));
        return toResponse(charts.saveAndFlush(chart));
    }

    @Transactional
    public void delete(String ownerId, UUID id) {
        charts.delete(owned(ownerId, id));
    }

    /** Called when a data source is deleted: its charts can never be drawn again. */
    @Transactional
    public int deleteChartsOfSource(String ownerId, UUID dataSourceId) {
        return charts.deleteAllForSource(ownerId, dataSourceId);
    }

    static ResponseStatusException staleVersion() {
        return new ResponseStatusException(HttpStatus.CONFLICT,
                "This chart was changed somewhere else. Reload it and make your changes again.");
    }

    /** Rules each chart type needs to be drawable. */
    static void checkShape(Chart.Type type, ChartConfig config) {
        boolean grouped = config.dimension() != null;
        boolean split = config.breakdown() != null;
        int measures = config.measures().size();
        String problem = switch (type) {
            case KPI -> grouped ? "A KPI card shows one total, so it cannot have a \"group by\" column."
                    : measures != 1 ? "A KPI card shows exactly one value." : null;
            case PIE -> !grouped ? "A pie chart needs a column to split by."
                    : measures != 1 ? "A pie chart shows exactly one value per slice." : null;
            case SCATTER -> !grouped ? "A scatter chart needs a column whose values become the points."
                    : measures != 2 ? "A scatter chart needs exactly two values: one across, one up." : null;
            case BAR, LINE, AREA -> !grouped ? "Choose a column for the " + switch (type) {
                case BAR -> "bars";
                case LINE -> "line";
                default -> "area";
            } + " to group by." : null;
            case TABLE -> null;
        };
        if (problem == null && split) {
            if (type != Chart.Type.BAR && type != Chart.Type.LINE && type != Chart.Type.AREA) {
                problem = "Only bar, line and area charts can be split into series.";
            } else if (measures != 1) {
                problem = "Splitting into series works with exactly one value.";
            } else if (config.breakdown().column().equals(config.dimension().column())) {
                problem = "Split by a different column than the one you group by.";
            }
        }
        if (problem != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, problem);
        }
    }

    private void requireSource(UUID dataSourceId, String accessToken) {
        try {
            dataSources.get(dataSourceId, accessToken);
        } catch (NotFoundException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That data source was not found.");
        }
    }

    private Chart owned(String ownerId, UUID id) {
        return charts.findByIdAndOwnerId(id, ownerId).orElseThrow(() -> new NotFoundException("Chart not found."));
    }

    public static ChartResponse toResponse(Chart chart) {
        return new ChartResponse(chart.getId(), chart.getName(), chart.getDataSourceId(), chart.getType(),
                JSON.readValue(chart.getConfig(), ChartConfig.class), chart.getCreatedAt(), chart.getUpdatedAt(),
                chart.getVersion());
    }
}
