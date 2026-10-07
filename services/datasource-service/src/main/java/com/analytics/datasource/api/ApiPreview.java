package com.analytics.datasource.api;

import com.analytics.datasource.source.ColumnType;
import tools.jackson.databind.JsonNode;

import java.util.List;

/**
 * What a connection test found.
 *
 * @param recordsPath the records path used; filled in automatically when it was left empty
 * @param rows        the first records, as objects keyed by column name
 */
public record ApiPreview(String recordsPath, long rowCount, List<Column> columns, List<JsonNode> rows) {

    public record Column(String name, ColumnType type) {
    }
}
