package com.analytics.datasource.source;

import com.analytics.datasource.PostgresTestConfiguration;
import com.analytics.datasource.outbox.OutboxRepository;
import com.analytics.datasource.storage.FileStorage;
import com.analytics.datasource.storage.FileStorage.StoredFile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "DATASOURCE_DB_PASSWORD=unused-testcontainers-provides-it",
        "app.storage.base-dir=${java.io.tmpdir}/datasource-test/data",
        "app.storage.staging-dir=${java.io.tmpdir}/datasource-test/staging",
        "app.outbox.relay-enabled=false",
        "spring.kafka.admin.auto-create=false",
        "management.tracing.sampling.probability=0",
        "management.otlp.metrics.export.enabled=false"
})
@Import(PostgresTestConfiguration.class)
class DataSourceControllerTest {

    private static final String CSV = "region,amount,day\nNorth,1200.50,2026-01-05\nSouth,800,2026-01-06\n";

    @Autowired
    WebApplicationContext context;

    @Autowired
    DataSourceRepository repository;

    @Autowired
    OutboxRepository outbox;

    @Autowired
    FileStorage storage;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        outbox.deleteAll();
        repository.deleteAll();
    }

    private static JwtRequestPostProcessor user(String id, String role) {
        return jwt().jwt(token -> token.subject(id).claim("roles", List.of(role)))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private static JwtRequestPostProcessor analyst(String id) {
        return user(id, "ANALYST");
    }

    private static MockMultipartFile csvFile() {
        return new MockMultipartFile("file", "sales.csv", "text/csv", CSV.getBytes(StandardCharsets.UTF_8));
    }

    private UUID upload(String owner, boolean keepOriginal) throws Exception {
        String body = mvc.perform(multipart("/datasources/upload").file(csvFile())
                        .param("keepOriginal", Boolean.toString(keepOriginal))
                        .with(analyst(owner)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(com.jayway.jsonpath.JsonPath.read(body, "$.id"));
    }

    private DataSource awaitFinished(UUID id) throws InterruptedException {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(60));
        while (Instant.now().isBefore(deadline)) {
            DataSource source = repository.findById(id).orElseThrow();
            if (source.getStatus() != DataSource.Status.PENDING) {
                return source;
            }
            Thread.sleep(200);
        }
        throw new AssertionError("Conversion did not finish in time");
    }

    @Test
    void servicesCanLookUpASourceForItsOwnerButPeopleCannot() throws Exception {
        DataSource source = repository.save(new DataSource("alice", "Sales 2026", DataSource.Type.FILE));

        mvc.perform(get("/internal/datasources/{id}", source.getId()).param("owner", "alice").with(user("svc", "SERVICE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Sales 2026"));
        mvc.perform(get("/internal/datasources/{id}", source.getId()).param("owner", "bob").with(user("svc", "SERVICE")))
                .andExpect(status().isNotFound());
        mvc.perform(get("/internal/datasources/{id}", source.getId()).param("owner", "alice").with(analyst("alice")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/internal/datasources/{id}", source.getId()).param("owner", "alice").with(user("alice", "ADMIN")))
                .andExpect(status().isForbidden());
    }

    @Test
    void requestWithoutTokenIsRejected() throws Exception {
        mvc.perform(get("/datasources")).andExpect(status().isUnauthorized());
    }

    @Test
    void usersSeeOnlyTheirOwnSources() throws Exception {
        repository.save(new DataSource("alice", "Sales 2026", DataSource.Type.FILE));
        repository.save(new DataSource("alice", "Weather API", DataSource.Type.API));
        repository.save(new DataSource("bob", "Bob's private data", DataSource.Type.FILE));

        mvc.perform(get("/datasources").with(analyst("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[*].name").value(containsInAnyOrder("Sales 2026", "Weather API")));
    }

    @Test
    void anotherUsersSourceLooksExactlyLikeAMissingOne() throws Exception {
        DataSource bobs = repository.save(new DataSource("bob", "Bob's private data", DataSource.Type.FILE));

        mvc.perform(get("/datasources/{id}", bobs.getId()).with(analyst("alice")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Data source not found."));
        mvc.perform(get("/datasources/{id}", bobs.getId()).with(analyst("bob")))
                .andExpect(status().isOk());
    }

    @Test
    void malformedIdGives400NotAServerError() throws Exception {
        mvc.perform(get("/datasources/not-a-uuid").with(analyst("alice"))).andExpect(status().isBadRequest());
    }

    @Test
    void uploadedCsvBecomesReadyWithColumnsAndOriginalIsDiscardedByDefault() throws Exception {
        UUID id = upload("alice", false);

        DataSource done = awaitFinished(id);
        assertThat(done.getStatus()).isEqualTo(DataSource.Status.READY);

        mvc.perform(get("/datasources/{id}", id).with(analyst("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("sales"))
                .andExpect(jsonPath("$.format").value("CSV"))
                .andExpect(jsonPath("$.rowCount").value(2))
                .andExpect(jsonPath("$.originalAvailable").value(false))
                .andExpect(jsonPath("$.columns[0].name").value("region"))
                .andExpect(jsonPath("$.columns[0].type").value("TEXT"))
                .andExpect(jsonPath("$.columns[1].type").value("DECIMAL"))
                .andExpect(jsonPath("$.columns[2].type").value("DATE"));

        assertThat(Files.exists(storage.localPath("alice", id, StoredFile.DATA))).isTrue();
        assertThat(Files.exists(storage.localPath("alice", id, StoredFile.ORIGINAL))).isFalse();
        mvc.perform(get("/datasources/{id}/original", id).with(analyst("alice"))).andExpect(status().isNotFound());

        assertThat(outbox.findByEventKeyOrderByCreatedAt(id.toString()))
                .extracting(e -> e.getEventType()).containsExactly("DataSourceReady");
    }

    @Test
    void keptOriginalCanBeDownloadedAndThenDiscarded() throws Exception {
        UUID id = upload("alice", true);
        assertThat(awaitFinished(id).getStatus()).isEqualTo(DataSource.Status.READY);

        mvc.perform(get("/datasources/{id}/original", id).with(analyst("alice")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("sales.csv")))
                .andExpect(content().bytes(CSV.getBytes(StandardCharsets.UTF_8)));

        mvc.perform(delete("/datasources/{id}/original", id).with(analyst("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.originalAvailable").value(false));

        mvc.perform(get("/datasources/{id}/original", id).with(analyst("alice"))).andExpect(status().isNotFound());
        assertThat(Files.exists(storage.localPath("alice", id, StoredFile.ORIGINAL))).isFalse();
        assertThat(Files.exists(storage.localPath("alice", id, StoredFile.DATA))).isTrue();
    }

    @Test
    void deletingASourceRemovesItsFiles() throws Exception {
        UUID id = upload("alice", true);
        awaitFinished(id);

        mvc.perform(delete("/datasources/{id}", id).with(analyst("alice"))).andExpect(status().isNoContent());

        assertThat(repository.findById(id)).isEmpty();
        assertThat(Files.exists(storage.localPath("alice", id, StoredFile.DATA).getParent())).isFalse();
        assertThat(outbox.findByEventKeyOrderByCreatedAt(id.toString()))
                .extracting(e -> e.getEventType()).containsExactly("DataSourceReady", "DataSourceDeleted");
    }

    @Test
    void viewersCannotUploadOrDelete() throws Exception {
        mvc.perform(multipart("/datasources/upload").file(csvFile()).with(user("victor", "VIEWER")))
                .andExpect(status().isForbidden());
        DataSource source = repository.save(new DataSource("victor", "Shared", DataSource.Type.FILE));
        mvc.perform(delete("/datasources/{id}", source.getId()).with(user("victor", "VIEWER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void unsupportedOrDisguisedFilesAreRejectedUpFront() throws Exception {
        mvc.perform(multipart("/datasources/upload")
                        .file(new MockMultipartFile("file", "tool.exe", "application/octet-stream", new byte[]{'M', 'Z', 0}))
                        .with(analyst("alice")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Unsupported file type")));

        mvc.perform(multipart("/datasources/upload")
                        .file(new MockMultipartFile("file", "report.xlsx", "application/octet-stream", CSV.getBytes(StandardCharsets.UTF_8)))
                        .with(analyst("alice")))
                .andExpect(status().isUnprocessableEntity());

        assertThat(repository.findAll()).isEmpty();
    }

    @Test
    void brokenFileEndsAsFailedWithAReadableReason() throws Exception {
        String body = mvc.perform(multipart("/datasources/upload")
                        .file(new MockMultipartFile("file", "broken.json", "application/json", "[{\"a\": 1}, {".getBytes(StandardCharsets.UTF_8)))
                        .param("keepOriginal", "true")
                        .with(analyst("alice")))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(com.jayway.jsonpath.JsonPath.read(body, "$.id"));

        DataSource failed = awaitFinished(id);
        assertThat(failed.getStatus()).isEqualTo(DataSource.Status.FAILED);
        assertThat(failed.getErrorMessage()).isEqualTo("The file is not valid JSON.");
        assertThat(failed.isOriginalAvailable()).isFalse();
        assertThat(Files.exists(storage.localPath("alice", id, StoredFile.ORIGINAL))).isFalse();
    }
}
