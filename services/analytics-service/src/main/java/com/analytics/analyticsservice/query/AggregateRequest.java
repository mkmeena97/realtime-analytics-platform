package com.analytics.analyticsservice.query;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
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
 * @param breakdown       optional second column that splits each group into series (stacked or grouped
 *                        charts); needs a dimension and exactly one measure
 * @param breakdownLimit  series kept by size (1 to 7, default 7); the rest are combined into "Other"
 *
 * <p>Unknown fields (such as a saved chart's display settings) are ignored.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AggregateRequest(
        @Valid Dimension dimension,
        @NotEmpty @Size(max = 5) List<@Valid Measure> measures,
        @Size(max = 200) String search,
        @Size(max = 20) List<TableRequest.@Valid Filter> filters,
        GroupSort sort,
        @Min(1) @Max(500) Integer limit,
        @Valid Breakdown breakdown,
        @Min(1) @Max(MAX_SERIES) Integer breakdownLimit) {

    public static final int DEFAULT_LIMIT = 50;
    /** Seven series plus "Other" fit the eight-colour palette without ever reusing a colour. */
    public static final int MAX_SERIES = 7;

    public AggregateRequest {
        filters = filters == null ? List.of() : List.copyOf(filters);
        sort = sort == null ? GroupSort.VALUE_DESC : sort;
        limit = limit == null ? DEFAULT_LIMIT : limit;
        breakdownLimit = breakdownLimit == null ? MAX_SERIES : breakdownLimit;
    }

    /** Convenience for requests without a breakdown. */
    public AggregateRequest(Dimension dimension, List<Measure> measures, String search, List<TableRequest.Filter> filters,
                            GroupSort sort, Integer limit) {
        this(dimension, measures, search, filters, sort, limit, null, null);
    }

    /** @param column the column whose values become separate series */
    public record Breakdown(@NotBlank String column) {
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
