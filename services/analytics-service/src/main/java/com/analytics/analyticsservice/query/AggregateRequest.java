package com.analytics.analyticsservice.query;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Grouped and summarised data for a chart: one row per value of the dimension, one number per measure.
 * Without a dimension the result is a single row, as a KPI card needs.
 *
 * @param dimension what to group by, or null for a single total
 * @param measures  1 to 5 numbers to compute per group
 * @param sort      order of the groups
 * @param limit     most groups to return (1 to 500, default 50); the rest are counted, not returned
 */
public record AggregateRequest(
        @Valid Dimension dimension,
        @NotEmpty @Size(max = 5) List<@Valid Measure> measures,
        @Size(max = 200) String search,
        @Size(max = 20) List<TableRequest.@Valid Filter> filters,
        GroupSort sort,
        @Min(1) @Max(500) Integer limit) {

    public static final int DEFAULT_LIMIT = 50;

    public AggregateRequest {
        filters = filters == null ? List.of() : List.copyOf(filters);
        sort = sort == null ? GroupSort.VALUE_DESC : sort;
        limit = limit == null ? DEFAULT_LIMIT : limit;
    }

    /** @param granularity for date and time columns only: how to bucket them; default DAY */
    public record Dimension(@NotBlank String column, Granularity granularity) {
    }

    public enum Granularity { DAY, WEEK, MONTH, QUARTER, YEAR }

    /** @param column the column to summarise; may be empty only for COUNT, which then counts rows */
    public record Measure(String column, @NotNull Aggregation aggregation) {
    }

    public enum Aggregation { COUNT, COUNT_DISTINCT, SUM, AVG, MIN, MAX }

    /** VALUE sorts by the first measure; LABEL sorts by the dimension (dates in time order). */
    public enum GroupSort { VALUE_DESC, VALUE_ASC, LABEL_ASC, LABEL_DESC }
}
