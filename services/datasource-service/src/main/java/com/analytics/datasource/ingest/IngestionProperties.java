package com.analytics.datasource.ingest;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Limits that keep one upload from exhausting the service.
 *
 * @param maxRows           rows accepted per file
 * @param maxColumns        columns accepted per file
 * @param maxExcelBytes     Excel files are read fully into memory, so they get a lower size limit
 * @param duckdbMemoryLimit memory DuckDB may use per conversion before spilling to disk, e.g. "1GB"
 * @param duckdbThreads     threads DuckDB may use per conversion
 * @param sandbox           restrict DuckDB to the conversion's own folder (recommended)
 */
@ConfigurationProperties(prefix = "app.ingest")
public record IngestionProperties(long maxRows, int maxColumns, long maxExcelBytes,
                                  String duckdbMemoryLimit, int duckdbThreads, boolean sandbox) {
}
