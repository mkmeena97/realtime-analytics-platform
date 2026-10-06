package com.analytics.analyticsservice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "app")
public record AnalyticsProperties(Storage storage, DatasourceService datasourceService, Query query) {

    public record Storage(String baseDir) {
    }

    public record DatasourceService(String url, Duration connectTimeout, Duration readTimeout) {
    }

    /**
     * @param timeout           a query is cancelled after this long
     * @param duckdbMemoryLimit memory one query may use before spilling to disk, e.g. "1GB"
     * @param duckdbThreads     threads one query may use
     */
    public record Query(Duration timeout, String duckdbMemoryLimit, int duckdbThreads) {
    }
}
