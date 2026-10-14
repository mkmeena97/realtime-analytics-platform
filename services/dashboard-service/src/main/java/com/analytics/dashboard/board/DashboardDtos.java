package com.analytics.dashboard.board;

import com.analytics.dashboard.chart.ChartDtos.ChartResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class DashboardDtos {

    public static final int COLUMNS = 12;
    public static final int MAX_WIDGETS = 30;

    private DashboardDtos() {
    }

    /**
     * A chart's place on the grid: column {@code x} (0-11) and width {@code w} in columns; row
     * {@code y} and height {@code h} in rows.
     */
    public record WidgetRequest(UUID id, @NotNull UUID chartId,
                                @Min(0) @Max(COLUMNS - 1) int x, @Min(0) @Max(10_000) int y,
                                @Min(1) @Max(COLUMNS) int w, @Min(1) @Max(24) int h) {
    }

    /** @param version for updates: the version that was edited; a stale one is refused (409) */
    public record DashboardRequest(@NotBlank @Size(max = 200) String name, @Size(max = 1000) String description,
                                   @NotNull @Size(max = MAX_WIDGETS) List<@Valid @NotNull WidgetRequest> widgets,
                                   Long version) {
    }

    public record WidgetResponse(UUID id, UUID chartId, int x, int y, int w, int h) {
    }

    public record DashboardSummary(UUID id, String name, String description, int widgetCount,
                                   Instant createdAt, Instant updatedAt) {
    }

    /** A dashboard with its widgets and the charts they show, so the page can draw it in one request. */
    public record DashboardResponse(UUID id, String name, String description, List<WidgetResponse> widgets,
                                    List<ChartResponse> charts, Instant createdAt, Instant updatedAt, long version) {
    }
}
