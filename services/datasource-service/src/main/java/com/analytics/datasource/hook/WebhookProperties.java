package com.analytics.datasource.hook;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param maxBytes          largest delivery accepted
 * @param maxRecords        most records in one delivery
 * @param maxPending        deliveries waiting per source before new ones are refused
 * @param applyIntervalMs   how often waiting deliveries are added to the data
 * @param applierEnabled    false in tests that apply deliveries themselves
 */
@ConfigurationProperties(prefix = "app.webhooks")
public record WebhookProperties(long maxBytes, int maxRecords, int maxPending, long applyIntervalMs, boolean applierEnabled) {
}
