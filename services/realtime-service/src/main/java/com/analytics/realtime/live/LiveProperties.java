package com.analytics.realtime.live;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

/**
 * @param allowedOrigins         browser origins allowed to open a live connection
 * @param maxConnectionsPerUser  open tabs per user
 * @param maxConnections         open connections per instance
 * @param pingInterval           keep-alive ping, so proxies do not drop quiet connections
 */
@ConfigurationProperties(prefix = "app.live")
public record LiveProperties(List<String> allowedOrigins, int maxConnectionsPerUser, int maxConnections,
                             Duration pingInterval) {
}
