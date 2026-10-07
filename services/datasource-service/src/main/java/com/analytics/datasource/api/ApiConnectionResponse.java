package com.analytics.datasource.api;

import java.util.List;

/** A stored API connection. The secret itself is never returned, only whether one is stored. */
public record ApiConnectionResponse(String name, String url, ApiConfig.Method method, List<ApiConfig.Header> headers,
                                    String body, String recordsPath, ApiConfig.AuthType authType, String authName,
                                    String username, boolean hasSecret, int refreshIntervalSeconds) {
}
