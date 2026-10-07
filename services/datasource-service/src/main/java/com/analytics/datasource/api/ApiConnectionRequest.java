package com.analytics.datasource.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * An API connection as entered by the user.
 *
 * @param secret the token, password or API key; on update, leave it empty to keep the stored one
 * @param refreshIntervalSeconds how often to fetch, 30 seconds to 24 hours (default 5 minutes)
 */
public record ApiConnectionRequest(
        @Size(max = 200) String name,
        @NotBlank @Size(max = 2000) String url,
        ApiConfig.Method method,
        @Size(max = 20) List<@Valid HeaderRequest> headers,
        @Size(max = 100_000) String body,
        @Size(max = 200) String recordsPath,
        ApiConfig.AuthType authType,
        @Size(max = 100) String authName,
        @Size(max = 200) String username,
        @Size(max = 4000) String secret,
        Integer refreshIntervalSeconds) {

    public record HeaderRequest(@NotBlank @Size(max = 100) String name, @Size(max = 1000) String value) {
    }
}
