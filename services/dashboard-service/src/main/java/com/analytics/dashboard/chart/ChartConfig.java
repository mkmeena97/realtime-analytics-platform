package com.analytics.dashboard.chart;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * What a chart shows. It mirrors the analytics service's aggregate request, so the frontend can send
 * it there as is. Column names are checked by the analytics service when the chart is drawn.
 */
public record ChartConfig(
        @Valid Dimension dimension,
        @NotEmpty @Size(max = 5) List<@Valid Measure> measures,
        @Size(max = 20) List<@Valid Filter> filters,
        GroupSort sort,
        @Min(1) @Max(500) Integer limit) {

    public ChartConfig {
        filters = filters == null ? List.of() : List.copyOf(filters);
        sort = sort == null ? GroupSort.VALUE_DESC : sort;
        limit = limit == null ? 50 : limit;
    }

    public record Dimension(@NotBlank @Size(max = 255) String column, Granularity granularity) {
    }

    public enum Granularity { DAY, WEEK, MONTH, QUARTER, YEAR }

    public record Measure(@Size(max = 255) String column, @NotNull Aggregation aggregation) {
    }

    public enum Aggregation { COUNT, COUNT_DISTINCT, SUM, AVG, MIN, MAX }

    public record Filter(@NotBlank @Size(max = 255) String column, @NotNull Operator operator,
                         @Size(max = 500) String value, @Size(max = 100) List<@Size(max = 500) String> values) {
    }

    public enum Operator {
        EQ, NE, GT, GTE, LT, LTE, CONTAINS, NOT_CONTAINS, STARTS_WITH, IN, IS_NULL, NOT_NULL
    }

    public enum GroupSort { VALUE_DESC, VALUE_ASC, LABEL_ASC, LABEL_DESC }
}
