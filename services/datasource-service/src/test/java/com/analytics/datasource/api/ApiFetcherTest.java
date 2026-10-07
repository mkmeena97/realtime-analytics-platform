package com.analytics.datasource.api;

import com.analytics.datasource.ingest.IngestionException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApiFetcherTest {

    @TempDir
    Path dir;

    TestApi api;
    ApiFetcher fetcher;

    @BeforeEach
    void setUp() throws Exception {
        api = new TestApi();
        fetcher = new ApiFetcher(new UrlGuard(true), 1024, Duration.ofSeconds(5), Duration.ofSeconds(5));
    }

    @AfterEach
    void tearDown() {
        api.close();
    }

    private ApiConfig config(String url, ApiConfig.AuthType auth, String authName) {
        return new ApiConfig(url, ApiConfig.Method.GET, List.of(new ApiConfig.Header("X-Tenant", "acme")), null, "",
                auth, authName, auth == ApiConfig.AuthType.BASIC ? "ada" : null);
    }

    @Test
    void sendsCredentialsAndHeadersAndSavesTheBody() throws Exception {
        api.answer("/items", new TestApi.Answer(200, "[{\"id\":1}]", Map.of("ETag", "\"v1\"")));

        ApiFetcher.Fetched fetched = fetcher.fetch(config(api.url("/items"), ApiConfig.AuthType.BEARER, null),
                "tok", null, dir.resolve("body.json"));

        assertThat(Files.readString(fetched.bodyFile())).isEqualTo("[{\"id\":1}]");
        assertThat(fetched.etag()).isEqualTo("\"v1\"");
        TestApi.Seen seen = api.requests.getFirst();
        assertThat(seen.header("Authorization")).isEqualTo("Bearer tok");
        assertThat(seen.header("X-Tenant")).isEqualTo("acme");
    }

    @Test
    void supportsEveryAuthenticationStyle() {
        api.answer("/items", TestApi.Answer.json("[]"));

        fetcher.fetch(config(api.url("/items"), ApiConfig.AuthType.BASIC, null), "pw", null, dir.resolve("a"));
        fetcher.fetch(config(api.url("/items"), ApiConfig.AuthType.API_KEY_HEADER, "X-API-Key"), "k1", null, dir.resolve("b"));
        fetcher.fetch(config(api.url("/items?page=2"), ApiConfig.AuthType.API_KEY_QUERY, "api_key"), "k 2", null, dir.resolve("c"));

        assertThat(api.requests.get(0).header("Authorization")).isEqualTo("Basic YWRhOnB3");
        assertThat(api.requests.get(1).header("X-API-Key")).isEqualTo("k1");
        assertThat(api.requests.get(2).query()).isEqualTo("page=2&api_key=k+2");
    }

    @Test
    void notModifiedWhenTheEtagMatches() {
        api.answer("/items", new TestApi.Answer(200, "[]", Map.of("ETag", "\"v1\"")));

        ApiFetcher.Fetched fetched = fetcher.fetch(config(api.url("/items"), ApiConfig.AuthType.NONE, null),
                null, "\"v1\"", dir.resolve("body.json"));

        assertThat(fetched.notModified()).isTrue();
    }

    @Test
    void redirectsAreFollowedButCredentialsStayWithTheOriginalHost() throws Exception {
        api.answer("/old", new TestApi.Answer(302, "", Map.of("Location", api.otherHostUrl("/new"))));
        api.answer("/new", TestApi.Answer.json("[{\"id\":2}]"));

        ApiFetcher.Fetched fetched = fetcher.fetch(config(api.url("/old"), ApiConfig.AuthType.BEARER, null),
                "tok", null, dir.resolve("body.json"));

        assertThat(Files.readString(fetched.bodyFile())).contains("\"id\":2");
        assertThat(api.requests.get(0).header("Authorization")).isEqualTo("Bearer tok");
        assertThat(api.requests.get(1).header("Authorization")).isNull();
    }

    @Test
    void privateAddressesAreBlockedByDefault() {
        ApiFetcher strict = new ApiFetcher(new UrlGuard(false), 1024, Duration.ofSeconds(5), Duration.ofSeconds(5));
        assertThatThrownBy(() -> strict.fetch(config(api.url("/x"), ApiConfig.AuthType.NONE, null), null, null, dir.resolve("b")))
                .isInstanceOf(IngestionException.class)
                .hasMessageContaining("private or internal network");
        assertThat(api.requests).isEmpty();
    }

    @Test
    void errorsAreExplainedWithoutLeakingTheBody() {
        api.answer("/secret", new TestApi.Answer(401, "{\"detail\":\"internal-token-xyz\"}", Map.of()));
        assertThatThrownBy(() -> fetcher.fetch(config(api.url("/secret"), ApiConfig.AuthType.NONE, null), null, null, dir.resolve("b")))
                .hasMessageContaining("HTTP 401")
                .hasMessageNotContaining("internal-token-xyz");
    }

    @Test
    void tooLargeAnswersAreRefused() {
        api.answer("/big", TestApi.Answer.json("[" + "{\"a\":1},".repeat(300) + "{\"a\":1}]"));
        assertThatThrownBy(() -> fetcher.fetch(config(api.url("/big"), ApiConfig.AuthType.NONE, null), null, null, dir.resolve("b")))
                .hasMessageContaining("larger than");
    }
}
