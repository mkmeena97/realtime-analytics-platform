package com.analytics.datasource.hook;

import com.analytics.datasource.PostgresTestConfiguration;
import com.analytics.datasource.outbox.OutboxEvent;
import com.analytics.datasource.outbox.OutboxRepository;
import com.analytics.datasource.source.DataSource;
import com.analytics.datasource.source.DataSourceRepository;
import com.analytics.datasource.source.SourceColumn;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "DATASOURCE_DB_PASSWORD=unused-testcontainers-provides-it",
        "app.storage.base-dir=${java.io.tmpdir}/datasource-hook-test/data",
        "app.storage.staging-dir=${java.io.tmpdir}/datasource-hook-test/staging",
        "app.outbox.relay-enabled=false",
        "app.api-sources.scheduler-enabled=false",
        "app.webhooks.applier-enabled=false",
        "app.webhooks.max-records=50",
        "spring.kafka.admin.auto-create=false",
        "management.tracing.sampling.probability=0",
        "management.otlp.metrics.export.enabled=false"
})
@Import(PostgresTestConfiguration.class)
class WebhookIntegrationTest {

    @Autowired
    WebApplicationContext context;
    @Autowired
    DataSourceRepository sources;
    @Autowired
    PushBatchRepository batches;
    @Autowired
    OutboxRepository outbox;
    @Autowired
    PushApplier applier;
    @Autowired
    TransactionTemplate tx;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        outbox.deleteAll();
        batches.deleteAll();
        sources.deleteAll();
    }

    private static JwtRequestPostProcessor user(String id, String role) {
        return jwt().jwt(token -> token.subject(id).claim("roles", List.of(role)))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private record Created(UUID id, String token) {
    }

    private Created create(String mode) throws Exception {
        String body = mvc.perform(post("/datasources/push").with(user("alice", "ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"Sensors\", \"mode\": \"" + mode + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.source.type").value("PUSH"))
                .andExpect(jsonPath("$.source.status").value("PENDING"))
                .andExpect(jsonPath("$.source.hookEnabled").value(true))
                .andExpect(jsonPath("$.source.pushMode").value(mode))
                .andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(body, "$.token");
        assertThat(token).startsWith("whk_").hasSizeGreaterThan(40);
        assertThat(body).contains("\"hookTokenHint\":\"" + token.substring(token.length() - 4) + "\"");
        return new Created(UUID.fromString(JsonPath.read(body, "$.source.id")), token);
    }

    private ResultActions push(UUID id, String token, String json) throws Exception {
        return mvc.perform(post("/hooks/{id}", id).header("X-Webhook-Token", token)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private List<String> events(UUID id) {
        return outbox.findByEventKeyOrderByCreatedAt(id.toString()).stream().map(OutboxEvent::getEventType).toList();
    }

    private DataSource load(UUID id) {
        return tx.execute(s -> {
            DataSource source = sources.findById(id).orElseThrow();
            source.getColumns().size();
            return source;
        });
    }

    @Test
    void deliveredRecordsAreAddedToTheDataAndAnnounced() throws Exception {
        Created hook = create("APPEND");

        push(hook.id(), hook.token(), "[{\"sensor\": \"A\", \"temp\": 21.5}, {\"sensor\": \"B\", \"temp\": 19}]")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.accepted").value(2));
        mvc.perform(post("/hooks/{id}", hook.id()).param("token", hook.token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"records\": [{\"sensor\": \"A\", \"temp\": 22.0}]}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.accepted").value(1));
        assertThat(load(hook.id()).getStatus()).isEqualTo(DataSource.Status.PENDING); // added a moment later

        assertThat(applier.applyWaiting()).isEqualTo(1);
        DataSource ready = load(hook.id());
        assertThat(ready.getStatus()).isEqualTo(DataSource.Status.READY);
        assertThat(ready.getRowCount()).isEqualTo(3);
        assertThat(ready.getColumns()).extracting(SourceColumn::getName).containsExactly("sensor", "temp", "received_at");
        assertThat(ready.getColumns().get(2).getDataType().name()).isEqualTo("TIMESTAMP");
        assertThat(ready.getLastPushAt()).isNotNull();
        assertThat(batches.count()).isZero();
        assertThat(events(hook.id())).containsExactly("DataSourceReady");

        // A new field becomes a new column; earlier rows have no value in it.
        push(hook.id(), hook.token(), "{\"sensor\": \"C\", \"temp\": 18, \"humidity\": 40}").andExpect(status().isAccepted());
        applier.applyWaiting();
        DataSource more = load(hook.id());
        assertThat(more.getRowCount()).isEqualTo(4);
        assertThat(more.getColumns()).extracting(SourceColumn::getName).contains("humidity");
        assertThat(events(hook.id())).containsExactly("DataSourceReady", "DataSourceRefreshed");
        assertThat(applier.applyWaiting()).isZero(); // nothing waiting
    }

    @Test
    void replaceModeKeepsOnlyTheLatestDelivery() throws Exception {
        Created hook = create("REPLACE");
        push(hook.id(), hook.token(), "[{\"item\": \"a\"}, {\"item\": \"b\"}, {\"item\": \"c\"}]").andExpect(status().isAccepted());
        push(hook.id(), hook.token(), "[{\"item\": \"x\"}]").andExpect(status().isAccepted());
        applier.applyWaiting();
        assertThat(load(hook.id()).getRowCount()).isEqualTo(1);
    }

    @Test
    void onlyTheRightTokenIsAccepted() throws Exception {
        Created hook = create("APPEND");
        push(hook.id(), "whk_wrong", "{\"a\": 1}").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Unknown webhook or wrong token."));
        mvc.perform(post("/hooks/{id}", hook.id()).contentType(MediaType.APPLICATION_JSON).content("{\"a\": 1}"))
                .andExpect(status().isUnauthorized());
        push(UUID.randomUUID(), hook.token(), "{\"a\": 1}").andExpect(status().isUnauthorized());

        String body = mvc.perform(post("/datasources/{id}/hook-token", hook.id()).with(user("alice", "ANALYST")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String fresh = JsonPath.read(body, "$.token");
        push(hook.id(), hook.token(), "{\"a\": 1}").andExpect(status().isUnauthorized()); // the old token stopped working
        push(hook.id(), fresh, "{\"a\": 1}").andExpect(status().isAccepted());

        mvc.perform(post("/datasources/{id}/hook-token", hook.id()).with(user("bob", "ANALYST"))).andExpect(status().isNotFound());
        mvc.perform(post("/datasources/push").with(user("vera", "VIEWER")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\": \"x\", \"mode\": \"APPEND\"}")).andExpect(status().isForbidden());
        assertThat(load(hook.id()).getHookTokenHash()).doesNotContain(fresh).hasSize(64);
    }

    @Test
    void badDeliveriesAreRefusedWithAReason() throws Exception {
        Created hook = create("APPEND");
        push(hook.id(), hook.token(), "not json").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("The delivery is not valid JSON."));
        push(hook.id(), hook.token(), "[1, 2]").andExpect(status().isBadRequest());
        push(hook.id(), hook.token(), "[]").andExpect(status().isBadRequest());
        StringBuilder many = new StringBuilder("[");
        for (int i = 0; i < 51; i++) {
            many.append(i == 0 ? "" : ",").append("{\"n\": ").append(i).append('}');
        }
        push(hook.id(), hook.token(), many.append(']').toString()).andExpect(status().isContentTooLarge());
        assertThat(batches.count()).isZero();
    }

    @Test
    void anApiSourcesWebhookRefreshesItNow() throws Exception {
        DataSource api = DataSource.apiSource("alice", "Orders", "{\"url\": \"https://example.com/orders\"}", 3600);
        api.refreshFailed("not yet", Instant.now()); // next refresh is far away
        UUID id = sources.save(api).getId();

        String body = mvc.perform(post("/datasources/{id}/hook-token", id).with(user("alice", "ANALYST")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(body, "$.token");
        mvc.perform(post("/hooks/{id}", id).header("X-Webhook-Token", token))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("refreshing"));
        assertThat(Duration.between(Instant.now(), load(id).getNextRefreshAt()).abs()).isLessThan(Duration.ofSeconds(10));

        mvc.perform(delete("/datasources/{id}/hook-token", id).with(user("alice", "ANALYST")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hookEnabled").value(false));
        mvc.perform(post("/hooks/{id}", id).header("X-Webhook-Token", token)).andExpect(status().isUnauthorized());
    }
}
