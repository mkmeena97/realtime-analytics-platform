package com.analytics.datasource.api;

import com.analytics.datasource.PostgresTestConfiguration;
import com.analytics.datasource.outbox.OutboxEvent;
import com.analytics.datasource.outbox.OutboxRepository;
import com.analytics.datasource.source.DataSource;
import com.analytics.datasource.source.DataSourceRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "DATASOURCE_DB_PASSWORD=unused-testcontainers-provides-it",
        "app.storage.base-dir=${java.io.tmpdir}/datasource-api-test/data",
        "app.storage.staging-dir=${java.io.tmpdir}/datasource-api-test/staging",
        "app.outbox.relay-enabled=false",
        "app.api-sources.allow-private-networks=true",
        "app.api-sources.scheduler-enabled=false",
        "spring.kafka.admin.auto-create=false",
        "management.tracing.sampling.probability=0",
        "management.otlp.metrics.export.enabled=false"
})
@Import(PostgresTestConfiguration.class)
class ApiSourceIntegrationTest {

    private static final TestApi API;

    static {
        try {
            API = new TestApi();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @AfterAll
    static void stopApi() {
        API.close();
    }

    @Autowired
    WebApplicationContext context;
    @Autowired
    DataSourceRepository repository;
    @Autowired
    OutboxRepository outbox;
    @Autowired
    RefreshWorker worker;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        outbox.deleteAll();
        repository.deleteAll();
        API.requests.clear();
        API.answer("/orders", TestApi.Answer.json("""
                {"meta": {"page": 1}, "data": {"items": [
                  {"id": 1, "region": "North", "amount": 120.5, "customer": {"name": "Ada"}},
                  {"id": 2, "region": "South", "amount": 80, "customer": {"name": "Linus"}}
                ]}}"""));
    }

    private static JwtRequestPostProcessor user(String id, String role) {
        return jwt().jwt(token -> token.subject(id).claim("roles", List.of(role)))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private static String connection(String name, String recordsPath, int interval) {
        return """
                {"name": "%s", "url": "%s", "method": "GET", "recordsPath": "%s",
                 "headers": [{"name": "X-Tenant", "value": "acme"}],
                 "authType": "BEARER", "secret": "tok-123", "refreshIntervalSeconds": %d}
                """.formatted(name, API.url("/orders"), recordsPath, interval);
    }

    private UUID create(String owner) throws Exception {
        String body = mvc.perform(post("/datasources/api").with(user(owner, "ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON).content(connection("Orders", "data.items", 60)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.type").value("API"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(body, "$.id"));
    }

    private List<String> events(UUID id) {
        return outbox.findByEventKeyOrderByCreatedAt(id.toString()).stream().map(OutboxEvent::getEventType).toList();
    }

    @Test
    void testingAConnectionFindsTheRecordsAndShowsAPreview() throws Exception {
        mvc.perform(post("/datasources/api/test").with(user("alice", "ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON).content(connection("Orders", "", 60)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recordsPath").value("data.items"))
                .andExpect(jsonPath("$.rowCount").value(2))
                .andExpect(jsonPath("$.columns[*].name").value(org.hamcrest.Matchers.contains(
                        "id", "region", "amount", "customer.name")))
                .andExpect(jsonPath("$.rows", hasSize(2)))
                .andExpect(jsonPath("$.rows[0]['customer.name']").value("Ada"));

        assertThat(API.requests.getFirst().header("Authorization")).isEqualTo("Bearer tok-123");
        assertThat(repository.count()).isZero();
    }

    @Test
    void credentialsAreStoredEncryptedAndNeverReturned() throws Exception {
        UUID id = create("alice");

        String stored = repository.findById(id).orElseThrow().getApiSecret();
        assertThat(stored).startsWith("v1:").doesNotContain("tok-123");

        String body = mvc.perform(get("/datasources/{id}/api", id).with(user("alice", "ANALYST")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasSecret").value(true))
                .andExpect(jsonPath("$.recordsPath").value("data.items"))
                .andExpect(jsonPath("$.headers[0].name").value("X-Tenant"))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("tok-123").doesNotContain(stored);

        mvc.perform(get("/datasources/{id}/api", id).with(user("bob", "ANALYST"))).andExpect(status().isNotFound());
    }

    @Test
    void refreshesStoreNewDataOnlyWhenItChanges() throws Exception {
        UUID id = create("alice");

        worker.refresh(id);
        DataSource first = repository.findById(id).orElseThrow();
        assertThat(first.getStatus()).isEqualTo(DataSource.Status.READY);
        assertThat(first.getRowCount()).isEqualTo(2);
        assertThat(first.getLastRefreshStatus()).isEqualTo(DataSource.RefreshStatus.CHANGED);
        assertThat(first.getNextRefreshAt()).isCloseTo(Instant.now().plusSeconds(60), within(Duration.ofSeconds(10)));
        assertThat(events(id)).containsExactly("DataSourceReady");
        assertThat(API.requests.getFirst().header("X-Tenant")).isEqualTo("acme");

        worker.refresh(id);
        assertThat(repository.findById(id).orElseThrow().getLastRefreshStatus()).isEqualTo(DataSource.RefreshStatus.UNCHANGED);
        assertThat(events(id)).containsExactly("DataSourceReady");

        API.answer("/orders", TestApi.Answer.json("""
                {"data": {"items": [{"id": 1, "region": "North", "amount": 1},
                                    {"id": 2, "region": "South", "amount": 2},
                                    {"id": 3, "region": "East", "amount": 3}]}}"""));
        worker.refresh(id);
        DataSource changed = repository.findById(id).orElseThrow();
        assertThat(changed.getRowCount()).isEqualTo(3);
        assertThat(changed.getLastRefreshStatus()).isEqualTo(DataSource.RefreshStatus.CHANGED);
        assertThat(events(id)).containsExactly("DataSourceReady", "DataSourceRefreshed");

        mvc.perform(get("/datasources/{id}", id).with(user("alice", "VIEWER")))
                .andExpect(jsonPath("$.columns", hasSize(3)))
                .andExpect(jsonPath("$.refreshIntervalSeconds").value(60))
                .andExpect(jsonPath("$.lastRefreshStatus").value("CHANGED"));
    }

    @Test
    void anEmptyRecordsPathIsFoundOnTheFirstFetchAndRemembered() throws Exception {
        String body = mvc.perform(post("/datasources/api").with(user("alice", "ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON).content(connection("Orders", "", 60)))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonPath.read(body, "$.id"));

        worker.refresh(id);

        assertThat(repository.findById(id).orElseThrow().getRowCount()).isEqualTo(2);
        mvc.perform(get("/datasources/{id}/api", id).with(user("alice", "ANALYST")))
                .andExpect(jsonPath("$.recordsPath").value("data.items"));

        worker.refresh(id);
        assertThat(repository.findById(id).orElseThrow().getLastRefreshStatus()).isEqualTo(DataSource.RefreshStatus.UNCHANGED);
    }

    @Test
    void unchangedEtagSkipsTheDownload() throws Exception {
        API.answer("/orders", new TestApi.Answer(200, "{\"data\": {\"items\": [{\"id\": 1}]}}",
                Map.of("ETag", "\"abc\"")));
        UUID id = create("alice");

        worker.refresh(id);
        worker.refresh(id);

        assertThat(API.requests.get(1).header("If-None-Match")).isEqualTo("\"abc\"");
        assertThat(repository.findById(id).orElseThrow().getLastRefreshStatus()).isEqualTo(DataSource.RefreshStatus.UNCHANGED);
    }

    @Test
    void failuresKeepTheLastGoodDataAndBackOff() throws Exception {
        UUID id = create("alice");
        worker.refresh(id);

        API.answer("/orders", new TestApi.Answer(503, "", Map.of()));
        worker.refresh(id);

        DataSource source = repository.findById(id).orElseThrow();
        assertThat(source.getStatus()).isEqualTo(DataSource.Status.READY);
        assertThat(source.getRowCount()).isEqualTo(2);
        assertThat(source.getLastRefreshStatus()).isEqualTo(DataSource.RefreshStatus.FAILED);
        assertThat(source.getLastRefreshError()).contains("HTTP 503");
        assertThat(source.getConsecutiveFailures()).isEqualTo(1);
        assertThat(source.getNextRefreshAt()).isCloseTo(Instant.now().plusSeconds(120), within(Duration.ofSeconds(10)));
        assertThat(events(id)).containsExactly("DataSourceReady", "DataSourceRefreshFailed");
    }

    @Test
    void aSourceThatNeverLoadedFailsWithTheReason() throws Exception {
        API.answer("/orders", new TestApi.Answer(401, "", Map.of()));
        UUID id = create("alice");

        worker.refresh(id);

        DataSource source = repository.findById(id).orElseThrow();
        assertThat(source.getStatus()).isEqualTo(DataSource.Status.FAILED);
        assertThat(source.getErrorMessage()).contains("HTTP 401");
        assertThat(events(id)).containsExactly("DataSourceFailed");
    }

    @Test
    void editingKeepsTheSecretWhenNoneIsEnteredAndRefreshesAtOnce() throws Exception {
        UUID id = create("alice");
        String secretBefore = repository.findById(id).orElseThrow().getApiSecret();

        mvc.perform(put("/datasources/{id}/api", id).with(user("alice", "ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(connection("Orders v2", "data.items", 300).replace("\"tok-123\"", "\"\"")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Orders v2"));

        DataSource edited = repository.findById(id).orElseThrow();
        assertThat(edited.getApiSecret()).isEqualTo(secretBefore);
        assertThat(edited.getRefreshIntervalSeconds()).isEqualTo(300);
        assertThat(edited.getNextRefreshAt()).isBeforeOrEqualTo(Instant.now());
    }

    @Test
    void dueSourcesAreClaimedOnce() throws Exception {
        UUID id = create("alice");

        List<UUID> first = repository.claimDueRefreshes(10, 300);
        List<UUID> second = repository.claimDueRefreshes(10, 300);

        assertThat(first).containsExactly(id);
        assertThat(second).isEmpty();
    }

    @Test
    void manualRefreshMakesTheSourceDue() throws Exception {
        UUID id = create("alice");
        repository.claimDueRefreshes(10, 300);

        mvc.perform(post("/datasources/{id}/refresh", id).with(user("alice", "ANALYST")))
                .andExpect(status().isAccepted());

        assertThat(repository.claimDueRefreshes(10, 300)).containsExactly(id);
    }

    @Test
    void credentialsMustNotBePutInPlainHeaders() throws Exception {
        String body = connection("Orders", "data.items", 60)
                .replace("\"X-Tenant\"", "\"Authorization\"");
        mvc.perform(post("/datasources/api").with(user("alice", "ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("authentication settings")));
    }

    @Test
    void invalidIntervalsAndMissingSecretsAreRejected() throws Exception {
        mvc.perform(post("/datasources/api").with(user("alice", "ANALYST")).contentType(MediaType.APPLICATION_JSON)
                        .content(connection("Orders", "data.items", 5)))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(post("/datasources/api").with(user("alice", "ANALYST")).contentType(MediaType.APPLICATION_JSON)
                        .content(connection("Orders", "data.items", 60).replace("\"tok-123\"", "null")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("Enter the access token."));
    }

    @Test
    void viewersCannotConnectApis() throws Exception {
        mvc.perform(post("/datasources/api").with(user("alice", "VIEWER"))
                        .contentType(MediaType.APPLICATION_JSON).content(connection("Orders", "data.items", 60)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/datasources/api/test").with(user("alice", "VIEWER"))
                        .contentType(MediaType.APPLICATION_JSON).content(connection("Orders", "", 60)))
                .andExpect(status().isForbidden());
    }
}
