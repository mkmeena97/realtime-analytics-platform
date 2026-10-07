package com.analytics.datasource.api;

import java.util.List;

/**
 * How to call an API and where its records are. Never holds a secret: the token, password or key is
 * stored separately, encrypted (see {@link SecretBox}).
 *
 * @param headers     extra request headers, e.g. Accept-Language (not for secrets: they are shown to users)
 * @param body        request body for POST, usually JSON
 * @param recordsPath where the list of records is in the response, e.g. "data.items"; empty for the
 *                    response itself
 * @param authName    header name (API_KEY_HEADER) or query parameter name (API_KEY_QUERY)
 * @param username    user name for BASIC
 */
public record ApiConfig(String url, Method method, List<Header> headers, String body, String recordsPath,
                        AuthType authType, String authName, String username) {

    public ApiConfig {
        method = method == null ? Method.GET : method;
        headers = headers == null ? List.of() : List.copyOf(headers);
        authType = authType == null ? AuthType.NONE : authType;
        recordsPath = recordsPath == null ? "" : recordsPath.strip();
    }

    public enum Method { GET, POST }

    public enum AuthType { NONE, BEARER, BASIC, API_KEY_HEADER, API_KEY_QUERY }

    public record Header(String name, String value) {
    }

    public ApiConfig withRecordsPath(String path) {
        return new ApiConfig(url, method, headers, body, path, authType, authName, username);
    }

    public boolean needsSecret() {
        return authType != AuthType.NONE;
    }
}
