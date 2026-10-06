package com.analytics.dashboard.chart;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class ChartDtos {

    private ChartDtos() {
    }

    /**
     * @param version for updates: the version the user edited; a stale version is refused, so two
     *                people editing the same chart cannot silently overwrite each other
     */
    public record ChartRequest(@NotBlank @Size(max = 200) String name, @NotNull UUID dataSourceId,
                               @NotNull Chart.Type type, @NotNull @Valid ChartConfig config, Long version) {
    }

    public record ChartResponse(UUID id, String name, UUID dataSourceId, Chart.Type type, ChartConfig config,
                                Instant createdAt, Instant updatedAt, long version) {
    }
}
