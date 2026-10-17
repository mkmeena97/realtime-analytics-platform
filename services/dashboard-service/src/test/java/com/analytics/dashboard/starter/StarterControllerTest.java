package com.analytics.dashboard.starter;

import com.analytics.common.datasource.DataSourceClient;
import com.analytics.common.datasource.SourceInfo;
import com.analytics.common.datasource.SourceInfo.Column;
import com.analytics.common.datasource.SourceInfo.ColumnType;
import com.analytics.dashboard.PostgresTestConfiguration;
import com.analytics.dashboard.board.DashboardRepository;
import com.analytics.dashboard.chart.ChartRepository;
import com.analytics.dashboard.events.DataSourceEventsListener;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "DASHBOARD_DB_PASSWORD=unused-testcontainers-provides-it",
        "spring.kafka.listener.auto-startup=false",
        "management.tracing.sampling.probability=0",
        "management.otlp.metrics.export.enabled=false"
})
@Import(PostgresTestConfiguration.class)
class StarterControllerTest {

    private static final UUID SALES = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000001");
    private static final UUID PENDING = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final List<Column> COLUMNS = List.of(new Column("region", ColumnType.TEXT),
            new Column("revenue", ColumnType.DECIMAL), new Column("day", ColumnType.DATE));

    @Autowired
    WebApplicationContext context;
    @Autowired
    StarterDashboardRepository starters;
    @Autowired
    DashboardRepository dashboards;
    @Autowired
    ChartRepository charts;
    @Autowired
    DataSourceEventsListener events;

    @MockitoBean
    DataSourceClient dataSources;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        starters.deleteAll();
        dashboards.deleteAll();
        charts.deleteAll();
        when(dataSources.list(any())).thenReturn(List.of(
                new SourceInfo(SALES, "Sales 2026", "READY", 500L, null),
                new SourceInfo(PENDING, "Still loading", "PENDING", null, null)));
        when(dataSources.get(eq(SALES), any())).thenReturn(new SourceInfo(SALES, "Sales 2026", "READY", 500L, COLUMNS));
    }

    private static JwtRequestPostProcessor alice() {
        return jwt().jwt(t -> t.subject("alice").claim("roles", List.of("ANALYST")))
                .authorities(new SimpleGrantedAuthority("ROLE_ANALYST"));
    }

    @Test
    void eachReadySourceGetsOneOverviewDashboardWithStarterCharts() throws Exception {
        String body = mvc.perform(post("/dashboards/starters").with(alice()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].dataSourceId").value(SALES.toString()))
                .andReturn().getResponse().getContentAsString();
        String dashboardId = JsonPath.read(body, "$[0].dashboardId");

        mvc.perform(get("/dashboards/{id}", dashboardId).with(alice()))
                .andExpect(jsonPath("$.name").value("Sales 2026 overview"))
                .andExpect(jsonPath("$.widgets", hasSize(9)))
                .andExpect(jsonPath("$.charts", hasSize(9)));

        // Asking again creates nothing new.
        mvc.perform(post("/dashboards/starters").with(alice())).andExpect(jsonPath("$", hasSize(1)));
        assertThat(dashboards.count()).isEqualTo(1);
        assertThat(charts.count()).isEqualTo(9);
    }

    @Test
    void requestsAtTheSameMomentCreateOnlyOneOverview() throws Exception {
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(4);
        try {
            List<java.util.concurrent.Future<?>> calls = new java.util.ArrayList<>();
            for (int i = 0; i < 4; i++) {
                calls.add(pool.submit(() -> {
                    mvc.perform(post("/dashboards/starters").with(alice())).andExpect(status().isOk());
                    return null;
                }));
            }
            for (java.util.concurrent.Future<?> call : calls) {
                call.get(30, java.util.concurrent.TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(dashboards.count()).isEqualTo(1);
        assertThat(charts.count()).isEqualTo(9);
        assertThat(starters.count()).isEqualTo(1);
    }

    @Test
    void aDeletedOverviewIsNotCreatedAgain() throws Exception {
        String body = mvc.perform(post("/dashboards/starters").with(alice())).andReturn().getResponse().getContentAsString();
        String dashboardId = JsonPath.read(body, "$[0].dashboardId");

        mvc.perform(delete("/dashboards/{id}", dashboardId).with(alice())).andExpect(status().isNoContent());
        mvc.perform(post("/dashboards/starters").with(alice()))
                .andExpect(jsonPath("$[0].dashboardId").isEmpty());
        assertThat(dashboards.count()).isZero();
    }

    @Test
    void deletingTheSourceRemovesItsOverview() throws Exception {
        mvc.perform(post("/dashboards/starters").with(alice()));

        events.onEvent("""
                {"type": "DataSourceDeleted", "dataSourceId": "%s", "ownerId": "alice"}""".formatted(SALES));

        assertThat(dashboards.count()).isZero();
        assertThat(charts.count()).isZero();
        assertThat(starters.count()).isZero();
    }
}
