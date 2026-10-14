package com.analytics.dashboard.board;

import com.analytics.common.datasource.DataSourceClient;
import com.analytics.dashboard.PostgresTestConfiguration;
import com.analytics.dashboard.chart.Chart;
import com.analytics.dashboard.chart.ChartRepository;
import com.analytics.dashboard.chart.ChartService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "DASHBOARD_DB_PASSWORD=unused-testcontainers-provides-it",
        "spring.kafka.listener.auto-startup=false",
        "management.tracing.sampling.probability=0",
        "management.otlp.metrics.export.enabled=false"
})
@Import(PostgresTestConfiguration.class)
class DashboardControllerTest {

    private static final UUID SALES = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final String KPI = "{\"dimension\":null,\"measures\":[{\"column\":\"revenue\",\"aggregation\":\"SUM\"}]}";

    @Autowired
    WebApplicationContext context;
    @Autowired
    DashboardRepository dashboards;
    @Autowired
    ChartRepository charts;
    @Autowired
    ChartService chartService;

    @MockitoBean
    DataSourceClient dataSources;

    MockMvc mvc;
    UUID aliceChart;
    UUID aliceChart2;
    UUID bobChart;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        dashboards.deleteAll();
        charts.deleteAll();
        aliceChart = charts.save(new Chart("alice", SALES, "Total revenue", Chart.Type.KPI, KPI)).getId();
        aliceChart2 = charts.save(new Chart("alice", SALES, "Orders", Chart.Type.KPI, KPI)).getId();
        bobChart = charts.save(new Chart("bob", SALES, "Bob's revenue", Chart.Type.KPI, KPI)).getId();
    }

    private static JwtRequestPostProcessor user(String id, String role) {
        return jwt().jwt(token -> token.subject(id).claim("roles", List.of(role)))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private static String body(String name, String widgets, Long version) {
        return """
                {"name": "%s", "description": "Weekly numbers", "widgets": [%s]%s}
                """.formatted(name, widgets, version == null ? "" : ", \"version\": " + version);
    }

    private static String widget(UUID chartId, int x, int y, int w, int h) {
        return "{\"chartId\": \"%s\", \"x\": %d, \"y\": %d, \"w\": %d, \"h\": %d}".formatted(chartId, x, y, w, h);
    }

    private ResultActions create(String owner, String json) throws Exception {
        return mvc.perform(post("/dashboards").with(user(owner, "ANALYST"))
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private UUID createdId(ResultActions result) throws Exception {
        return UUID.fromString(JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id"));
    }

    @Test
    void createsADashboardAndReturnsItsChartsInOneResponse() throws Exception {
        UUID id = createdId(create("alice", body("Sales overview",
                widget(aliceChart, 0, 0, 6, 4) + "," + widget(aliceChart2, 6, 0, 6, 4), null))
                .andExpect(status().isCreated()));

        mvc.perform(get("/dashboards/{id}", id).with(user("alice", "VIEWER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Sales overview"))
                .andExpect(jsonPath("$.widgets", hasSize(2)))
                .andExpect(jsonPath("$.widgets[0].id").isNotEmpty())
                .andExpect(jsonPath("$.charts", hasSize(2)))
                .andExpect(jsonPath("$.charts[*].name").value(org.hamcrest.Matchers.containsInAnyOrder("Total revenue", "Orders")));

        mvc.perform(get("/dashboards").with(user("alice", "VIEWER")))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].widgetCount").value(2));
    }

    @Test
    void anotherUsersDashboardOrChartIsOffLimits() throws Exception {
        UUID id = createdId(create("alice", body("Mine", widget(aliceChart, 0, 0, 6, 4), null)));

        mvc.perform(get("/dashboards/{id}", id).with(user("bob", "ANALYST"))).andExpect(status().isNotFound());
        mvc.perform(get("/dashboards").with(user("bob", "ANALYST"))).andExpect(jsonPath("$", hasSize(0)));
        create("alice", body("Sneaky", widget(bobChart, 0, 0, 6, 4), null)).andExpect(status().isBadRequest());
    }

    @Test
    void savingWithAnOldVersionIsRefused() throws Exception {
        String created = create("alice", body("Layout", widget(aliceChart, 0, 0, 6, 4), null))
                .andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonPath.read(created, "$.id"));
        long version = ((Number) JsonPath.read(created, "$.version")).longValue();

        String moved = body("Layout", widget(aliceChart, 6, 2, 6, 4), version);
        String saved = mvc.perform(put("/dashboards/{id}", id).with(user("alice", "ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON).content(moved))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.widgets[0].x").value(6))
                .andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(((Number) JsonPath.read(saved, "$.version")).longValue())
                .isGreaterThan(version);

        mvc.perform(put("/dashboards/{id}", id).with(user("alice", "ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON).content(moved))
                .andExpect(status().isConflict());
    }

    @Test
    void layoutsMustFitTheGrid() throws Exception {
        create("alice", body("Too wide", widget(aliceChart, 8, 0, 6, 4), null)).andExpect(status().isBadRequest());
        create("alice", body("Too tall", widget(aliceChart, 0, 0, 6, 30), null)).andExpect(status().isBadRequest());
        create("alice", body("", "", null)).andExpect(status().isBadRequest());
    }

    @Test
    void deletingAChartRemovesItFromDashboards() throws Exception {
        UUID id = createdId(create("alice", body("Two charts",
                widget(aliceChart, 0, 0, 6, 4) + "," + widget(aliceChart2, 6, 0, 6, 4), null)));

        mvc.perform(delete("/charts/{id}", aliceChart).with(user("alice", "ANALYST"))).andExpect(status().isNoContent());
        mvc.perform(get("/dashboards/{id}", id).with(user("alice", "VIEWER")))
                .andExpect(jsonPath("$.widgets", hasSize(1)))
                .andExpect(jsonPath("$.widgets[0].chartId").value(aliceChart2.toString()));

        chartService.deleteChartsOfSource("alice", SALES);
        mvc.perform(get("/dashboards/{id}", id).with(user("alice", "VIEWER")))
                .andExpect(jsonPath("$.widgets", hasSize(0)));
    }

    @Test
    void viewersCanOpenButNotChangeDashboards() throws Exception {
        UUID id = createdId(create("alice", body("Read only", widget(aliceChart, 0, 0, 6, 4), null)));

        mvc.perform(post("/dashboards").with(user("alice", "VIEWER")).contentType(MediaType.APPLICATION_JSON)
                .content(body("New", "", null))).andExpect(status().isForbidden());
        mvc.perform(delete("/dashboards/{id}", id).with(user("alice", "VIEWER"))).andExpect(status().isForbidden());
        mvc.perform(delete("/dashboards/{id}", id).with(user("alice", "ANALYST"))).andExpect(status().isNoContent());
    }
}
