package com.analytics.datasource.api;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Settings for API sources.
 *
 * @param allowPrivateNetworks allow API addresses on private networks and localhost (development only)
 * @param maxResponseBytes     largest API answer accepted
 * @param connectTimeout       time allowed to open a connection
 * @param requestTimeout       time allowed for the whole answer
 * @param schedulerEnabled     run scheduled refreshes on this instance
 * @param refreshWorkers       refreshes running at the same time
 * @param lease                how long a claimed refresh is reserved for this instance
 */
@ConfigurationProperties(prefix = "app.api-sources")
public record ApiSourceProperties(boolean allowPrivateNetworks, long maxResponseBytes, Duration connectTimeout,
                                  Duration requestTimeout, boolean schedulerEnabled, int refreshWorkers,
                                  Duration lease) {

    public static final int MIN_INTERVAL_SECONDS = 30;
    public static final int MAX_INTERVAL_SECONDS = 86_400;
}
