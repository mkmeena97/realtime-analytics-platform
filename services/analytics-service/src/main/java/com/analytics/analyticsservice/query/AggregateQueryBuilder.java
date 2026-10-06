package com.analytics.analyticsservice.query;

import com.analytics.analyticsservice.query.AggregateRequest.Aggregation;
import com.analytics.analyticsservice.query.AggregateRequest.Granularity;
import com.analytics.analyticsservice.query.AggregateRequest.Measure;
import com.analytics.common.datasource.SourceInfo.Column;
import com.analytics.common.datasource.SourceInfo.ColumnType;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Turns an {@link AggregateRequest} into a GROUP BY query. Same safety rules as tables (see
 * {@link QuerySql}); in addition, each aggregation must suit its column's type.
 */
public final class AggregateQueryBuilder {

    private AggregateQueryBuilder() {
    }

    /** What the chart needs to label its axes and legend. */
    public record Shape(DimensionInfo dimension, List<MeasureInfo> measures) {
    }

    public record DimensionInfo(String column, ColumnType type, Granularity granularity) {
    }

    public record MeasureInfo(String column, Aggregation aggregation, String label) {
    }

    public record Built(PreparedQuery query, Shape shape) {
    }

    public static Built build(Path parquet, List<Column> columns, AggregateRequest request) {
        Map<String, Column> known = QuerySql.known(columns);
        String from = QuerySql.from(parquet);
        List<Object> params = new ArrayList<>();
        String where = QuerySql.where(columns, request.search(), request.filters(), params);

        List<String> measureSql = new ArrayList<>();
        List<MeasureInfo> measureInfo = new ArrayList<>();
        for (Measure measure : request.measures()) {
            Column column = measure.column() == null || measure.column().isBlank()
                    ? null : QuerySql.require(known, measure.column(), "column");
            measureSql.add(aggregate(measure.aggregation(), column));
            measureInfo.add(new MeasureInfo(column == null ? null : column.name(), measure.aggregation(),
                    label(measure.aggregation(), column)));
        }

        if (request.dimension() == null) {
            String sql = "SELECT " + String.join(", ", measureSql) + from + where;
            PreparedQuery query = new PreparedQuery("SELECT 1", List.of(), sql, List.copyOf(params), measureSql.size());
            return new Built(query, new Shape(null, measureInfo));
        }

        Column dimColumn = QuerySql.require(known, request.dimension().column(), "column");
        Granularity granularity = granularity(dimColumn, request.dimension().granularity());
        String dim = dimension(dimColumn, granularity);

        List<String> select = new ArrayList<>();
        select.add(dim);
        select.addAll(measureSql);
        String order = switch (request.sort()) {
            case VALUE_DESC -> "2 DESC NULLS LAST, 1 ASC NULLS LAST";
            case VALUE_ASC -> "2 ASC NULLS LAST, 1 ASC NULLS LAST";
            case LABEL_ASC -> "1 ASC NULLS LAST";
            case LABEL_DESC -> "1 DESC NULLS LAST";
        };

        String countSql = "SELECT count(*) FROM (SELECT " + dim + from + where + " GROUP BY 1)";
        String dataSql = "SELECT " + String.join(", ", select) + from + where
                + " GROUP BY 1 ORDER BY " + order + " LIMIT ?";
        List<Object> dataParams = new ArrayList<>(params);
        dataParams.add((long) request.limit());
        PreparedQuery query = new PreparedQuery(countSql, List.copyOf(params), dataSql, List.copyOf(dataParams),
                select.size());
        return new Built(query, new Shape(new DimensionInfo(dimColumn.name(), dimColumn.type(), granularity), measureInfo));
    }

    private static String aggregate(Aggregation aggregation, Column column) {
        if (column == null) {
            if (aggregation != Aggregation.COUNT) {
                throw new InvalidQueryException("Choose a column to " + verb(aggregation) + ".");
            }
            return "count(*)";
        }
        String col = QuerySql.identifier(column.name());
        ColumnType type = column.type();
        boolean numeric = type == ColumnType.INTEGER || type == ColumnType.DECIMAL;
        boolean ordered = numeric || type == ColumnType.DATE || type == ColumnType.TIMESTAMP;
        return switch (aggregation) {
            case COUNT -> "count(" + col + ")";
            case COUNT_DISTINCT -> "count(DISTINCT " + col + ")";
            case SUM, AVG -> {
                if (!numeric) {
                    throw new InvalidQueryException("You can only " + verb(aggregation) + " number columns, and \""
                            + column.name() + "\" is " + typeName(type) + ".");
                }
                yield (aggregation == Aggregation.SUM ? "sum(" : "avg(") + col + ")";
            }
            case MIN, MAX -> {
                if (!ordered) {
                    throw new InvalidQueryException("Minimum and maximum need a number or date column, and \""
                            + column.name() + "\" is " + typeName(type) + ".");
                }
                yield (aggregation == Aggregation.MIN ? "min(" : "max(") + col + ")";
            }
        };
    }

    private static Granularity granularity(Column column, Granularity requested) {
        boolean temporal = column.type() == ColumnType.DATE || column.type() == ColumnType.TIMESTAMP;
        if (!temporal) {
            if (requested != null) {
                throw new InvalidQueryException("Grouping by day, week, month and so on needs a date column, and \""
                        + column.name() + "\" is " + typeName(column.type()) + ".");
            }
            return null;
        }
        return requested == null ? Granularity.DAY : requested;
    }

    /** Dates are bucketed and returned as plain dates, so labels sort and display naturally. */
    private static String dimension(Column column, Granularity granularity) {
        String col = QuerySql.identifier(column.name());
        if (granularity == null) {
            return col;
        }
        if (granularity == Granularity.DAY) {
            return "CAST(" + col + " AS DATE)";
        }
        String unit = granularity.name().toLowerCase(Locale.ROOT); // fixed set of words, never user text
        return "CAST(date_trunc('" + unit + "', " + col + ") AS DATE)";
    }

    static String label(Aggregation aggregation, Column column) {
        if (column == null) {
            return "Number of rows";
        }
        return switch (aggregation) {
            case COUNT -> "Count of " + column.name();
            case COUNT_DISTINCT -> "Distinct " + column.name();
            case SUM -> "Total " + column.name();
            case AVG -> "Average " + column.name();
            case MIN -> "Lowest " + column.name();
            case MAX -> "Highest " + column.name();
        };
    }

    private static String verb(Aggregation aggregation) {
        return switch (aggregation) {
            case SUM -> "add up";
            case AVG -> "average";
            case MIN -> "find the lowest of";
            case MAX -> "find the highest of";
            case COUNT_DISTINCT -> "count distinct values of";
            case COUNT -> "count";
        };
    }

    private static String typeName(ColumnType type) {
        return switch (type) {
            case TEXT -> "text";
            case BOOLEAN -> "yes/no";
            case INTEGER, DECIMAL -> "a number";
            case DATE -> "a date";
            case TIMESTAMP -> "a date and time";
        };
    }
}
