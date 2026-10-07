package com.analytics.datasource.api;

import com.analytics.datasource.ingest.IngestionException;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Turns what the user entered into a safe {@link ApiConfig}, with messages they can act on. */
final class ApiConfigValidator {

    private static final Pattern HEADER_NAME = Pattern.compile("^[!#$%&'*+.^_`|~0-9A-Za-z-]{1,100}$");
    private static final Pattern QUERY_NAME = Pattern.compile("^[\\w.\\-\\[\\]]{1,100}$");
    private static final Set<String> RESERVED_HEADERS = Set.of("host", "content-length", "connection", "expect",
            "upgrade", "transfer-encoding", "te", "trailer", "keep-alive", "proxy-connection", "if-none-match",
            "user-agent");
    private static final Set<String> SECRET_HEADERS = Set.of("authorization", "proxy-authorization", "cookie");

    private ApiConfigValidator() {
    }

    static ApiConfig toConfig(ApiConnectionRequest request) {
        ApiConfig.Method method = request.method() == null ? ApiConfig.Method.GET : request.method();
        ApiConfig.AuthType auth = request.authType() == null ? ApiConfig.AuthType.NONE : request.authType();

        List<ApiConfig.Header> headers = request.headers() == null ? List.of() : request.headers().stream()
                .filter(h -> h != null && h.name() != null && !h.name().isBlank())
                .map(h -> header(h.name().strip(), h.value() == null ? "" : h.value()))
                .toList();

        String recordsPath = request.recordsPath() == null ? "" : request.recordsPath().strip();
        if (!RecordsLocator.PATH.matcher(recordsPath).matches()) {
            throw new IngestionException("The records path should look like data.items: names separated by dots.");
        }

        String body = request.body();
        if (method == ApiConfig.Method.GET) {
            body = null;
        }

        String authName = request.authName() == null ? null : request.authName().strip();
        String username = request.username() == null ? null : request.username().strip();
        switch (auth) {
            case API_KEY_HEADER -> {
                if (authName == null || !HEADER_NAME.matcher(authName).matches()) {
                    throw new IngestionException("Enter the header name for the API key, e.g. X-API-Key.");
                }
                if (RESERVED_HEADERS.contains(authName.toLowerCase(Locale.ROOT))) {
                    throw new IngestionException("\"" + authName + "\" cannot be used for the API key.");
                }
            }
            case API_KEY_QUERY -> {
                if (authName == null || !QUERY_NAME.matcher(authName).matches()) {
                    throw new IngestionException("Enter the query parameter name for the API key, e.g. api_key.");
                }
            }
            case BASIC -> {
                if (username == null || username.isEmpty() || username.contains(":")) {
                    throw new IngestionException("Enter the user name for basic authentication (without \":\").");
                }
                authName = null;
            }
            default -> {
                authName = null;
                username = null;
            }
        }
        if (auth != ApiConfig.AuthType.BASIC) {
            username = null;
        }
        return new ApiConfig(request.url().strip(), method, headers, body, recordsPath, auth, authName, username);
    }

    static int interval(Integer requested) {
        int seconds = requested == null ? 300 : requested;
        if (seconds < ApiSourceProperties.MIN_INTERVAL_SECONDS || seconds > ApiSourceProperties.MAX_INTERVAL_SECONDS) {
            throw new IngestionException("The refresh interval must be between 30 seconds and 24 hours.");
        }
        return seconds;
    }

    private static ApiConfig.Header header(String name, String value) {
        if (!HEADER_NAME.matcher(name).matches()) {
            throw new IngestionException("\"" + name + "\" is not a valid header name.");
        }
        String lower = name.toLowerCase(Locale.ROOT);
        if (SECRET_HEADERS.contains(lower)) {
            throw new IngestionException("Set credentials in the authentication settings, not as the \"" + name
                    + "\" header, so they are stored encrypted.");
        }
        if (RESERVED_HEADERS.contains(lower)) {
            throw new IngestionException("The \"" + name + "\" header is set automatically and cannot be changed.");
        }
        if (value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0) {
            throw new IngestionException("Header values cannot contain line breaks.");
        }
        return new ApiConfig.Header(name, value);
    }
}
