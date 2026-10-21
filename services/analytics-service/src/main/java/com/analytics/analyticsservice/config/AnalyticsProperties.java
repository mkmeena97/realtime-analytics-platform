package com.analytics.analyticsservice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "app")
public record AnalyticsProperties(Storage storage, Query query) {

    public record Storage(String baseDir) {
    }

    /**
     * @param timeout           a query is cancelled after this long
     * @param duckdbMemoryLimit memory one query may use before spilling to disk, e.g. "1GB"
     * @param duckdbThreads     threads one query may use
     * @param exportTimeout     a download (CSV or Excel of many rows) is cancelled after this long
     */
    public record Query(Duration timeout, String duckdbMemoryLimit, int duckdbThreads, Duration exportTimeout) {

        public Query {
            exportTimeout = exportTimeout == null ? Duration.ofMinutes(2) : exportTimeout;
        }
    }
}
