package com.analytics.analyticsservice.query;

import com.analytics.common.datasource.SourceInfo.Column;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Turns a {@link TableRequest} into SQL for one page of rows. The shared safety rules live in {@link QuerySql}. */
public final class TableQueryBuilder {

    private TableQueryBuilder() {
    }

    public static PreparedQuery build(Path parquet, List<Column> columns, TableRequest request) {
        Map<String, Column> known = QuerySql.known(columns);
        String from = QuerySql.from(parquet);
        List<Object> params = new ArrayList<>();
        String where = QuerySql.where(columns, request.search(), request.filters(), params);

        List<String> order = new ArrayList<>();
        for (TableRequest.Sort sort : request.sort()) {
            Column column = QuerySql.require(known, sort.column(), "sort column");
            order.add(QuerySql.identifier(column.name())
                    + (sort.direction() == TableRequest.Direction.DESC ? " DESC" : " ASC") + " NULLS LAST");
        }
        order.add(QuerySql.ROW_NUMBER); // stable order, so pages never overlap or skip rows

        List<String> projection = new ArrayList<>();
        for (Column column : columns) {
            projection.add(QuerySql.identifier(column.name()));
        }

        String countSql = "SELECT count(*)" + from + where;
        String pageSql = "SELECT " + String.join(", ", projection) + from + where
                + " ORDER BY " + String.join(", ", order) + " LIMIT ? OFFSET ?";
        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add((long) request.size());
        pageParams.add((long) request.page() * request.size());
        return new PreparedQuery(countSql, List.copyOf(params), pageSql, List.copyOf(pageParams), columns.size());
    }
}
