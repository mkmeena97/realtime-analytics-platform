package com.analytics.dashboard.share;

import com.analytics.common.datasource.DataSourceClient;
import com.analytics.dashboard.PostgresTestConfiguration;
import com.analytics.dashboard.board.Dashboard;
import com.analytics.dashboard.board.DashboardRepository;
import com.analytics.dashboard.board.Widget;
import com.analytics.dashboard.chart.Chart;
import com.analytics.dashboard.chart.ChartRepository;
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
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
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
class SharingControllerTest {

    private static final UUID SALES = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final String KPI = "{\"dimension\":null,\"measures\":[{\"column\":\"revenue\",\"aggregation\":\"SUM\"}],\"filters\":[],\"sort\":\"VALUE_DESC\",\"limit\":50}";

    @Autowired
    WebApplicationContext context;
    @Autowired
    DashboardRepository dashboards;
    @Autowired
    DashboardShareRepository shares;
    @Autowired
    ChartRepository charts;

    @MockitoBean
    DataSourceClient dataSources;
    @MockitoBean
    KeycloakUsers users;
    @MockitoBean
    AnalyticsClient analytics;

    MockMvc mvc;
    UUID dashboardId;
    UUID widgetId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        shares.deleteAll();
        dashboards.deleteAll();
        charts.deleteAll();
        Chart chart = charts.save(new Chart("alice", SALES, "Total revenue", Chart.Type.KPI, KPI));
        charts.save(new Chart("alice", SALES, "Private chart", Chart.Type.KPI, KPI));
        widgetId = UUID.randomUUID();
        dashboardId = dashboards.save(new Dashboard("alice", "Sales", null,
                List.of(new Widget(widgetId, chart.getId(), 0, 0, 3, 3)))).getId();

        when(users.findByEmail(anyString())).thenReturn(Optional.empty());
        when(users.findByEmail("bob@example.com"))
                .thenReturn(Optional.of(new KeycloakUsers.User("bob", "bob@example.com", "Bob", "Builder", true)));
        when(users.findByEmail("alice@example.com"))
                .thenReturn(Optional.of(new KeycloakUsers.User("alice", "alice@example.com", "Alice", null, true)));
        when(analytics.aggregate(eq(SALES), eq("alice"), any()))
                .thenReturn(JsonMapper.builder().build().readTree("{\"rows\": [[53025]]}"));
    }

    private static JwtRequestPostProcessor user(String id, String role) {
        return jwt().jwt(token -> token.subject(id).claim("name", id.equals("alice") ? "Alice Admin" : id)
                        .claim("roles", List.of(role)))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private ResultActions share(String email) throws Exception {
        return mvc.perform(post("/dashboards/{id}/shares", dashboardId).with(user("alice", "ANALYST"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\": \"" + email + "\"}"));
    }

    @Test
    void aRecipientCanOpenTheDashboardAndItsChartDataButNothingElse() throws Exception {
        share("Bob@Example.com").andExpect(status().isOk())
                .andExpect(jsonPath("$.recipientId").value("bob"))
                .andExpect(jsonPath("$.name").value("Bob Builder"));

        mvc.perform(get("/dashboards/shared").with(user("bob", "VIEWER")))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("Sales"))
                .andExpect(jsonPath("$[0].sharedBy").value("Alice Admin"));
        mvc.perform(get("/dashboards/shared/{id}", dashboardId).with(user("bob", "VIEWER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.charts", hasSize(1)))
                .andExpect(jsonPath("$.charts[0].name").value("Total revenue"));
        mvc.perform(post("/dashboards/shared/{id}/widgets/{w}/data", dashboardId, widgetId).with(user("bob", "VIEWER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[0][0]").value(53025));

        // Not the owner's dashboard API, charts or other widgets.
        mvc.perform(get("/dashboards/{id}", dashboardId).with(user("bob", "ANALYST"))).andExpect(status().isNotFound());
        mvc.perform(put("/dashboards/{id}", dashboardId).with(user("bob", "ANALYST")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\": \"Mine now\", \"widgets\": []}")).andExpect(status().isNotFound());
        mvc.perform(get("/charts").with(user("bob", "ANALYST"))).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(post("/dashboards/shared/{id}/widgets/{w}/data", dashboardId, UUID.randomUUID()).with(user("bob", "VIEWER")))
                .andExpect(status().isNotFound());
    }

    @Test
    void peopleItIsNotSharedWithSeeNothing() throws Exception {
        share("bob@example.com");

        mvc.perform(get("/dashboards/shared").with(user("carol", "VIEWER"))).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/dashboards/shared/{id}", dashboardId).with(user("carol", "VIEWER"))).andExpect(status().isNotFound());
        mvc.perform(post("/dashboards/shared/{id}/widgets/{w}/data", dashboardId, widgetId).with(user("carol", "VIEWER")))
                .andExpect(status().isNotFound());
        verify(analytics, never()).aggregate(any(), eq("alice"), any());
    }

    @Test
    void removingAShareTakesEffectImmediately() throws Exception {
        share("bob@example.com");
        mvc.perform(get("/dashboards/{id}/shares", dashboardId).with(user("alice", "ANALYST")))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].email").value("bob@example.com"));

        mvc.perform(delete("/dashboards/{id}/shares/{r}", dashboardId, "bob").with(user("alice", "ANALYST")))
                .andExpect(status().isNoContent());

        mvc.perform(get("/dashboards/shared/{id}", dashboardId).with(user("bob", "VIEWER"))).andExpect(status().isNotFound());
    }

    @Test
    void onlyExistingOtherUsersCanBeAdded() throws Exception {
        share("nobody@example.com").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("No user with this email address. Ask an Admin to invite them first."));
        share("alice@example.com").andExpect(status().isUnprocessableEntity());
        share("not-an-email").andExpect(status().isBadRequest());
        share("bob@example.com").andExpect(status().isOk());
        share("bob@example.com").andExpect(status().isOk());
        mvc.perform(get("/dashboards/{id}/shares", dashboardId).with(user("alice", "ANALYST"))).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void onlyTheOwnerManagesSharing() throws Exception {
        mvc.perform(post("/dashboards/{id}/shares", dashboardId).with(user("bob", "ANALYST"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\": \"bob@example.com\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/dashboards/{id}/shares", dashboardId).with(user("alice", "VIEWER"))).andExpect(status().isForbidden());
    }

    @Test
    void theRealtimeServiceCanAskWhoSeesASource() throws Exception {
        share("bob@example.com");

        mvc.perform(get("/internal/sources/{id}/viewers", SALES).with(user("svc", "SERVICE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0]").value("bob"));
        mvc.perform(get("/internal/sources/{id}/viewers", SALES).with(user("alice", "ADMIN"))).andExpect(status().isForbidden());
    }

    @Test
    void theAlertServiceCanLoadAnOwnersDashboardForAReport() throws Exception {
        mvc.perform(get("/internal/dashboards/{id}", dashboardId).param("owner", "alice").with(user("svc", "SERVICE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Sales"))
                .andExpect(jsonPath("$.charts[0].name").value("Total revenue"))
                .andExpect(jsonPath("$.widgets", hasSize(1)));
        mvc.perform(get("/internal/dashboards/{id}", dashboardId).param("owner", "bob").with(user("svc", "SERVICE")))
                .andExpect(status().isNotFound());
        mvc.perform(get("/internal/dashboards/{id}", dashboardId).param("owner", "alice").with(user("alice", "ADMIN")))
                .andExpect(status().isForbidden());
    }

    @Test
    void theAlertServiceCanLoadADashboardForSomeoneItWasSharedWith() throws Exception {
        mvc.perform(get("/internal/dashboards/{id}/viewable", dashboardId).param("user", "bob").with(user("svc", "SERVICE")))
                .andExpect(status().isNotFound());
        share("bob@example.com");
        mvc.perform(get("/internal/dashboards/{id}/viewable", dashboardId).param("user", "bob").with(user("svc", "SERVICE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerId").value("alice"))
                .andExpect(jsonPath("$.shared").value(true))
                .andExpect(jsonPath("$.dashboard.name").value("Sales"));
        mvc.perform(get("/internal/dashboards/{id}/viewable", dashboardId).param("user", "alice").with(user("svc", "SERVICE")))
                .andExpect(jsonPath("$.shared").value(false));
    }

    @Test
    void aRecipientCanDrillDownOnlyAlongTheChartsPath() throws Exception {
        Chart regions = charts.save(new Chart("alice", SALES, "Revenue by region", Chart.Type.BAR,
                "{\"dimension\": {\"column\": \"region\"}, \"measures\": [{\"column\": \"revenue\", \"aggregation\": \"SUM\"}],"
                        + " \"drill\": [{\"column\": \"city\"}]}"));
        UUID barId = UUID.randomUUID();
        Dashboard board = dashboards.save(new Dashboard("alice", "Regions", null, List.of(new Widget(barId, regions.getId(), 0, 0, 6, 4))));
        mvc.perform(post("/dashboards/{id}/shares", board.getId()).with(user("alice", "ANALYST"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\": \"bob@example.com\"}")).andExpect(status().isOk());

        mvc.perform(post("/dashboards/shared/{id}/widgets/{w}/data", board.getId(), barId).with(user("bob", "VIEWER"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"path\": [\"North\"]}"))
                .andExpect(status().isOk());
        org.mockito.ArgumentCaptor<tools.jackson.databind.JsonNode> sent = org.mockito.ArgumentCaptor.forClass(tools.jackson.databind.JsonNode.class);
        verify(analytics, org.mockito.Mockito.atLeastOnce()).aggregate(eq(SALES), eq("alice"), sent.capture());
        assertThat(sent.getValue().path("dimension").path("column").asString()).isEqualTo("city");
        assertThat(sent.getValue().path("filters").get(0).path("value").asString()).isEqualTo("North");

        mvc.perform(post("/dashboards/shared/{id}/widgets/{w}/data", board.getId(), barId).with(user("bob", "VIEWER"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"path\": [\"North\", \"Pune\"]}"))
                .andExpect(status().isBadRequest());
    }
}
