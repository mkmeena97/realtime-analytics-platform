package com.analytics.datasource.api;

import com.analytics.datasource.api.ApiConfig.AuthType;
import com.analytics.datasource.ingest.IngestionException;

import javax.net.ssl.SSLException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.Objects;

/**
 * Calls an API and saves its response to a file. Redirects are followed by hand (at most three),
 * each one checked by the {@link UrlGuard}, and credentials are only sent to the original host.
 * Responses are capped in size and time. Error messages are written for users and never contain
 * the response body, the credential or the query string.
 */
public class ApiFetcher {

    private static final int MAX_REDIRECTS = 3;
    private static final String USER_AGENT = "AnalyticsPlatform/1.0";

    private final HttpClient client;
    private final UrlGuard guard;
    private final long maxBytes;
    private final Duration requestTimeout;

    public ApiFetcher(UrlGuard guard, long maxBytes, Duration connectTimeout, Duration requestTimeout) {
        this.guard = guard;
        this.maxBytes = maxBytes;
        this.requestTimeout = requestTimeout;
        this.client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(connectTimeout)
                .build();
    }

    /** Result of a call: either the API said "not modified", or the body is in {@code bodyFile}. */
    public record Fetched(boolean notModified, Path bodyFile, String etag) {
    }

    /**
     * @param secret   the decrypted credential, or null when the API needs none
     * @param etag     ETag from the last successful fetch, sent as If-None-Match; may be null
     * @param bodyFile where to write the response body
     */
    public Fetched fetch(ApiConfig config, String secret, String etag, Path bodyFile) {
        URI original = guard.check(withQueryKey(config, secret));
        URI uri = original;
        ApiConfig.Method method = config.method();
        for (int hop = 0; ; hop++) {
            boolean sameHost = Objects.equals(uri.getHost(), original.getHost())
                    && Objects.equals(uri.getScheme(), original.getScheme());
            HttpResponse<InputStream> response = send(build(config, method, uri, sameHost ? secret : null, etag));
            int code = response.statusCode();
            if (code >= 300 && code < 400 && code != 304) {
                close(response);
                if (hop >= MAX_REDIRECTS) {
                    throw new IngestionException("The API redirected too many times.");
                }
                String location = response.headers().firstValue("Location")
                        .orElseThrow(() -> new IngestionException("The API sent a redirect without an address."));
                uri = guard.check(uri.resolve(location).toString());
                if (code == 303 || ((code == 301 || code == 302) && method == ApiConfig.Method.POST)) {
                    method = ApiConfig.Method.GET;
                }
                continue;
            }
            if (code == 304) {
                close(response);
                return new Fetched(true, null, etag);
            }
            if (code < 200 || code >= 300) {
                close(response);
                throw new IngestionException(statusMessage(code));
            }
            save(response, bodyFile);
            return new Fetched(false, bodyFile, response.headers().firstValue("ETag").orElse(null));
        }
    }

    private HttpRequest build(ApiConfig config, ApiConfig.Method method, URI uri, String secret, String etag) {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri)
                .timeout(requestTimeout)
                .header("Accept", "application/json")
                .header("User-Agent", USER_AGENT);
        for (ApiConfig.Header header : config.headers()) {
            request.header(header.name(), header.value());
        }
        if (secret != null) {
            switch (config.authType()) {
                case BEARER -> request.setHeader("Authorization", "Bearer " + secret);
                case BASIC -> request.setHeader("Authorization", "Basic " + Base64.getEncoder()
                        .encodeToString((config.username() + ":" + secret).getBytes(StandardCharsets.UTF_8)));
                case API_KEY_HEADER -> request.setHeader(config.authName(), secret);
                default -> { /* NONE needs nothing; API_KEY_QUERY is already in the URL */ }
            }
        }
        if (etag != null) {
            request.header("If-None-Match", etag);
        }
        if (method == ApiConfig.Method.POST) {
            boolean hasContentType = config.headers().stream().anyMatch(h -> h.name().equalsIgnoreCase("Content-Type"));
            if (!hasContentType) {
                request.header("Content-Type", "application/json");
            }
            request.POST(HttpRequest.BodyPublishers.ofString(config.body() == null ? "" : config.body()));
        } else {
            request.GET();
        }
        return request.build();
    }

    private HttpResponse<InputStream> send(HttpRequest request) {
        try {
            return client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (HttpConnectTimeoutException e) {
            throw new IngestionException("Could not connect to the API in time. Check the address.");
        } catch (HttpTimeoutException e) {
            throw new IngestionException("The API did not answer within " + requestTimeout.toSeconds() + " seconds.");
        } catch (SSLException e) {
            throw new IngestionException("A secure connection to the API failed. Check that its HTTPS certificate is valid.");
        } catch (ConnectException e) {
            throw new IngestionException("Could not connect to the API. Check the address and that the API is online.");
        } catch (IOException e) {
            throw new IngestionException("Could not reach the API. Check the address and try again.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IngestionException("The request to the API was interrupted.");
        }
    }

    private void save(HttpResponse<InputStream> response, Path bodyFile) {
        long declared = response.headers().firstValueAsLong("Content-Length").orElse(-1);
        if (declared > maxBytes) {
            close(response);
            throw new IngestionException(tooLarge());
        }
        try (InputStream in = response.body(); OutputStream out = Files.newOutputStream(bodyFile)) {
            byte[] buffer = new byte[64 * 1024];
            long total = 0;
            int n;
            while ((n = in.read(buffer)) != -1) {
                total += n;
                if (total > maxBytes) {
                    throw new IngestionException(tooLarge());
                }
                out.write(buffer, 0, n);
            }
        } catch (IOException e) {
            throw new IngestionException("The API's answer could not be read completely. Try again.");
        }
    }

    private String tooLarge() {
        long mb = maxBytes / (1024 * 1024);
        return "The API's answer is larger than " + (mb > 0 ? mb + " MB." : maxBytes + " bytes.");
    }

    private static String withQueryKey(ApiConfig config, String secret) {
        if (config.authType() != AuthType.API_KEY_QUERY || secret == null) {
            return config.url();
        }
        String url = config.url().strip();
        int fragment = url.indexOf('#');
        String base = fragment < 0 ? url : url.substring(0, fragment);
        String param = URLEncoder.encode(config.authName(), StandardCharsets.UTF_8) + "="
                + URLEncoder.encode(secret, StandardCharsets.UTF_8);
        return base + (base.contains("?") ? "&" : "?") + param;
    }

    static String statusMessage(int code) {
        return switch (code) {
            case 400 -> "The API rejected the request (HTTP 400). Check the address, parameters and body.";
            case 401 -> "The API did not accept the credentials (HTTP 401). Check the authentication settings.";
            case 403 -> "The API denied access (HTTP 403). Check that the credentials are allowed to read this data.";
            case 404 -> "The API address was not found (HTTP 404). Check the URL.";
            case 405 -> "The API does not accept this method (HTTP 405). Try GET or POST.";
            case 429 -> "The API is limiting requests (HTTP 429). Choose a longer refresh interval.";
            default -> code >= 500
                    ? "The API had an error (HTTP " + code + "). It will be retried automatically."
                    : "The API answered with HTTP " + code + ".";
        };
    }

    private static void close(HttpResponse<InputStream> response) {
        try {
            response.body().close();
        } catch (IOException ignored) {
            // nothing to do
        }
    }
}
