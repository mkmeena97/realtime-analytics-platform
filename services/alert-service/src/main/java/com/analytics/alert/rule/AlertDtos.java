package com.analytics.alert.rule;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class AlertDtos {

    private AlertDtos() {
    }

    /** Same shape as a chart filter; the analytics service checks columns and values. */
    public record Filter(@NotBlank @Size(max = 255) String column, @NotBlank @Size(max = 20) String operator,
                         @Size(max = 500) String value, @Size(max = 100) List<@Size(max = 500) String> values) {
    }

    /**
     * @param column          the column to compute, or null to count rows
     * @param threshold       the limit; for INCREASES_BY and DECREASES_BY, a percentage
     * @param cooldownMinutes after an alert, wait at least this long before alerting again while the
     *                        condition still holds (0 to 7 days; default 60)
     * @param version         for updates: the version that was edited (a stale one is refused)
     */
    public record RuleRequest(@NotBlank @Size(max = 200) String name, @NotNull UUID dataSourceId,
                              @Size(max = 255) String column, @NotNull AlertRule.Aggregation aggregation,
                              @Size(max = 20) List<@Valid Filter> filters, @NotNull AlertRule.Condition condition,
                              @NotNull Double threshold, @Min(0) @Max(10080) Integer cooldownMinutes,
                              Boolean notifyEmail, Boolean enabled, Long version) {
    }

    public record RuleResponse(UUID id, String name, UUID dataSourceId, String dataSourceName, String column,
                               AlertRule.Aggregation aggregation, String metric, List<Filter> filters,
                               AlertRule.Condition condition, double threshold, String conditionText,
                               int cooldownMinutes, boolean notifyEmail, String emailTo, boolean enabled,
                               AlertRule.State state, Double lastValue, Instant lastCheckedAt, Instant lastTriggeredAt,
                               String lastError, Instant createdAt, Instant updatedAt, long version) {
    }

    public record Point(Instant at, double value) {
    }

    public record EventResponse(UUID id, UUID ruleId, String ruleName, String message, double value, Double previousValue,
                                Instant triggeredAt, boolean read, String emailStatus) {
    }
}
