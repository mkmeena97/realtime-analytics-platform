package com.analytics.common.datasource;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Where to reach the data source service.
 *
 * @param url            base URL, e.g. http://localhost:8066
 * @param connectTimeout how long to wait for a connection
 * @param readTimeout    how long to wait for an answer
 */
@ConfigurationProperties(prefix = "app.datasource-service")
public record DataSourceServiceProperties(String url, Duration connectTimeout, Duration readTimeout) {

    public DataSourceServiceProperties {
        connectTimeout = connectTimeout == null ? Duration.ofSeconds(2) : connectTimeout;
        readTimeout = readTimeout == null ? Duration.ofSeconds(5) : readTimeout;
    }
}
