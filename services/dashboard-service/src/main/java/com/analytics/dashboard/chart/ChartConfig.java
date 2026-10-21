package com.analytics.dashboard.chart;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * What a chart shows. It mirrors the analytics service's aggregate request, so the frontend can send
 * it there as is. Column names are checked by the analytics service when the chart is drawn.
 *
 * <p>{@code drill} is the drill-down path: clicking a group shows it broken down by the next column
 * (e.g. region, then city, then store). Without one, a chart over time drills into finer periods
 * (year, quarter, month, day).
 */
public record ChartConfig(
        @Valid Dimension dimension,
        @NotEmpty @Size(max = 5) List<@Valid Measure> measures,
        @Size(max = 20) List<@Valid Filter> filters,
        GroupSort sort,
        @Min(1) @Max(500) Integer limit,
        @Valid Breakdown breakdown,
        @Min(1) @Max(7) Integer breakdownLimit,
        @Valid Display display,
        @Size(max = 3) List<@Valid Dimension> drill) {

    /** Without a drill-down path. */
    public ChartConfig(Dimension dimension, List<Measure> measures, List<Filter> filters, GroupSort sort, Integer limit,
                       Breakdown breakdown, Integer breakdownLimit, Display display) {
        this(dimension, measures, filters, sort, limit, breakdown, breakdownLimit, display, null);
    }

    public ChartConfig {
        drill = drill == null ? List.of() : List.copyOf(drill);
        filters = filters == null ? List.of() : List.copyOf(filters);
        sort = sort == null ? GroupSort.VALUE_DESC : sort;
        limit = limit == null ? 50 : limit;
        breakdownLimit = breakdownLimit == null ? 7 : breakdownLimit;
        display = display == null ? Display.DEFAULT : display;
    }

    /** Splits each group into series by a second column (stacked or grouped bars, several lines). */
    public record Breakdown(@NotBlank @Size(max = 255) String column) {
    }

    /**
     * How the chart looks. Only the look: the data is the same whatever these say.
     *
     * @param numberFormat how values are written: AUTO, plain NUMBER, COMPACT (1.2K), CURRENCY, PERCENT (0.25 is 25%)
     * @param currency     ISO currency code for CURRENCY, e.g. INR, USD
     * @param decimals     fixed number of decimals, or null for automatic
     * @param showValues   write the value on each bar, point or slice
     * @param legend       AUTO (only with two or more series), SHOW or HIDE
     * @param colorIndex   colour of a single-series chart: a position in the platform palette (0-7)
     * @param stacked      stack series instead of placing them side by side
     * @param horizontal   bars run left to right
     * @param valueAxisTitle    title of the value axis
     * @param categoryAxisTitle title of the category axis
     */
    public record Display(NumberFormat numberFormat, @Pattern(regexp = "[A-Z]{3}") String currency,
                          @Min(0) @Max(4) Integer decimals, Boolean showValues, LegendMode legend,
                          @Min(0) @Max(7) Integer colorIndex, Boolean stacked, Boolean horizontal,
                          @Size(max = 60) String valueAxisTitle, @Size(max = 60) String categoryAxisTitle) {

        public static final Display DEFAULT = new Display(NumberFormat.AUTO, null, null, false, LegendMode.AUTO,
                null, false, false, null, null);

        public Display {
            numberFormat = numberFormat == null ? NumberFormat.AUTO : numberFormat;
            legend = legend == null ? LegendMode.AUTO : legend;
            showValues = Boolean.TRUE.equals(showValues);
            stacked = Boolean.TRUE.equals(stacked);
            horizontal = Boolean.TRUE.equals(horizontal);
        }
    }

    public enum NumberFormat { AUTO, NUMBER, COMPACT, CURRENCY, PERCENT }

    public enum LegendMode { AUTO, SHOW, HIDE }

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
