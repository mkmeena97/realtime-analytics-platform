package com.analytics.datasource.source;

import com.analytics.datasource.PostgresTestConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "DATASOURCE_DB_PASSWORD=unused-testcontainers-provides-it",
        "management.tracing.sampling.probability=0",
        "management.otlp.metrics.export.enabled=false"
})
@Import(PostgresTestConfiguration.class)
class DataSourceControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    DataSourceRepository repository;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        repository.deleteAll();
    }

    private static JwtRequestPostProcessor user(String id) {
        return jwt().jwt(token -> token.subject(id).claim("roles", List.of("ANALYST")))
                .authorities(new SimpleGrantedAuthority("ROLE_ANALYST"));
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

        mvc.perform(get("/datasources").with(user("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[*].name").value(org.hamcrest.Matchers.containsInAnyOrder("Sales 2026", "Weather API")));
    }

    @Test
    void anotherUsersSourceLooksExactlyLikeAMissingOne() throws Exception {
        DataSource bobs = repository.save(new DataSource("bob", "Bob's private data", DataSource.Type.FILE));

        mvc.perform(get("/datasources/{id}", bobs.getId()).with(user("alice")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Data source not found."));

        mvc.perform(get("/datasources/{id}", bobs.getId()).with(user("bob")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Bob's private data"))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void malformedIdGives400NotAServerError() throws Exception {
        mvc.perform(get("/datasources/not-a-uuid").with(user("alice")))
                .andExpect(status().isBadRequest());
    }
}
