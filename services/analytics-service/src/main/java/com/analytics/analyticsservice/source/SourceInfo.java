package com.analytics.analyticsservice.source;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;
import java.util.UUID;

/** What the analytics engine needs to know about a data source, as reported by the data source service. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SourceInfo(UUID id, String name, String status, Long rowCount, List<Column> columns) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Column(String name, ColumnType type) {
    }

    public enum ColumnType {
        TEXT,
        INTEGER,
        DECIMAL,
        BOOLEAN,
        DATE,
        TIMESTAMP
    }

    public boolean isReady() {
        return "READY".equals(status);
    }
}
