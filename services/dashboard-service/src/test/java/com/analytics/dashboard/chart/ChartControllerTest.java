package com.analytics.dashboard.chart;

import com.analytics.common.datasource.DataSourceClient;
import com.analytics.common.datasource.SourceInfo;
import com.analytics.common.web.NotFoundException;
import com.analytics.dashboard.PostgresTestConfiguration;
import com.analytics.dashboard.events.DataSourceEventsListener;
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
class ChartControllerTest {

    private static final UUID SALES = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID MISSING = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");

    private static final String BAR = """
            {"name": "Revenue by region", "dataSourceId": "%s", "type": "BAR",
             "config": {"dimension": {"column": "region"},
                        "measures": [{"column": "revenue", "aggregation": "SUM"}]}}""".formatted(SALES);

    @Autowired
    WebApplicationContext context;

    @Autowired
    ChartRepository repository;

    @Autowired
    DataSourceEventsListener events;

    @MockitoBean
    DataSourceClient dataSources;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        repository.deleteAll();
        when(dataSources.get(eq(SALES), any())).thenReturn(new SourceInfo(SALES, "Sales", "READY", 500L, List.of()));
        when(dataSources.get(eq(MISSING), any())).thenThrow(new NotFoundException("Data source not found."));
    }

    private static JwtRequestPostProcessor user(String id, String role) {
        return jwt().jwt(token -> token.subject(id).claim("roles", List.of(role)))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private static JwtRequestPostProcessor alice() {
        return user("alice", "ANALYST");
    }

    private ResultActions create(String body, JwtRequestPostProcessor who) throws Exception {
        return mvc.perform(post("/charts").with(who).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String createdId(String body) throws Exception {
        return JsonPath.read(create(body, alice()).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    @Test
    void savedChartComesBackWithItsSettings() throws Exception {
        String id = createdId(BAR);

        mvc.perform(get("/charts/{id}", id).with(alice()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Revenue by region"))
                .andExpect(jsonPath("$.type").value("BAR"))
                .andExpect(jsonPath("$.config.dimension.column").value("region"))
                .andExpect(jsonPath("$.config.measures[0].aggregation").value("SUM"))
                .andExpect(jsonPath("$.config.sort").value("VALUE_DESC"))
                .andExpect(jsonPath("$.config.limit").value(50))
                .andExpect(jsonPath("$.version").value(0));

        mvc.perform(get("/charts").with(alice())).andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(get("/charts").param("dataSourceId", MISSING.toString()).with(alice()))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void stackedChartsKeepTheirSplitAndDisplaySettings() throws Exception {
        String stacked = """
                {"name": "Revenue by month and region", "dataSourceId": "%s", "type": "AREA",
                 "config": {"dimension": {"column": "day", "granularity": "MONTH"}, "breakdown": {"column": "region"},
                            "breakdownLimit": 5, "measures": [{"column": "revenue", "aggregation": "SUM"}],
                            "display": {"stacked": true, "numberFormat": "CURRENCY", "currency": "INR", "decimals": 0,
                                        "legend": "SHOW", "valueAxisTitle": "Revenue"}}}""".formatted(SALES);
        String id = createdId(stacked);

        mvc.perform(get("/charts/{id}", id).with(alice()))
                .andExpect(jsonPath("$.type").value("AREA"))
                .andExpect(jsonPath("$.config.breakdown.column").value("region"))
                .andExpect(jsonPath("$.config.breakdownLimit").value(5))
                .andExpect(jsonPath("$.config.display.stacked").value(true))
                .andExpect(jsonPath("$.config.display.currency").value("INR"))
                .andExpect(jsonPath("$.config.display.horizontal").value(false))
                .andExpect(jsonPath("$.config.display.valueAxisTitle").value("Revenue"));
    }

    @Test
    void eachChartTypeGetsTheShapeItNeeds() throws Exception {
        String scatterOneValue = """
                {"name": "x", "dataSourceId": "%s", "type": "SCATTER",
                 "config": {"dimension": {"column": "region"}, "measures": [{"column": "revenue", "aggregation": "SUM"}]}}"""
                .formatted(SALES);
        create(scatterOneValue, alice()).andExpect(status().isBadRequest());

        String pieSplit = """
                {"name": "x", "dataSourceId": "%s", "type": "PIE",
                 "config": {"dimension": {"column": "region"}, "breakdown": {"column": "channel"},
                            "measures": [{"column": "revenue", "aggregation": "SUM"}]}}""".formatted(SALES);
        create(pieSplit, alice()).andExpect(status().isBadRequest());

        String table = """
                {"name": "Top regions", "dataSourceId": "%s", "type": "TABLE",
                 "config": {"dimension": {"column": "region"},
                            "measures": [{"column": "revenue", "aggregation": "SUM"}, {"aggregation": "COUNT"}]}}"""
                .formatted(SALES);
        create(table, alice()).andExpect(status().isCreated());

        String badColour = BAR.replace("\"measures\"", "\"display\": {\"colorIndex\": 12}, \"measures\"");
        create(badColour, alice()).andExpect(status().isBadRequest());
    }

    @Test
    void otherUsersCannotSeeOrChangeAChart() throws Exception {
        String id = createdId(BAR);
        JwtRequestPostProcessor bob = user("bob", "ANALYST");

        mvc.perform(get("/charts/{id}", id).with(bob)).andExpect(status().isNotFound());
        mvc.perform(delete("/charts/{id}", id).with(bob)).andExpect(status().isNotFound());
        mvc.perform(get("/charts").with(bob)).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void viewersCanReadButNotChange() throws Exception {
        create(BAR, user("victor", "VIEWER")).andExpect(status().isForbidden());
    }

    @Test
    void chartTypesMustBeDrawable() throws Exception {
        create("""
                {"name": "Total", "dataSourceId": "%s", "type": "KPI",
                 "config": {"dimension": {"column": "region"}, "measures": [{"aggregation": "COUNT"}]}}"""
                .formatted(SALES), alice())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("A KPI card shows one total, so it cannot have a \"group by\" column."));
        create("""
                {"name": "Share", "dataSourceId": "%s", "type": "PIE",
                 "config": {"dimension": {"column": "region"},
                            "measures": [{"aggregation": "COUNT"}, {"column": "revenue", "aggregation": "SUM"}]}}"""
                .formatted(SALES), alice())
                .andExpect(status().isBadRequest());
        create("""
                {"name": "Trend", "dataSourceId": "%s", "type": "LINE", "config": {"measures": [{"aggregation": "COUNT"}]}}"""
                .formatted(SALES), alice())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Choose a column for the line to group by."));
        create("""
                {"name": "", "dataSourceId": "%s", "type": "KPI", "config": {"measures": []}}""".formatted(SALES), alice())
                .andExpect(status().isBadRequest());
    }

    @Test
    void chartsNeedASourceTheUserOwns() throws Exception {
        create(BAR.replace(SALES.toString(), MISSING.toString()), alice())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("That data source was not found."));
    }

    @Test
    void updatesUseTheVersionToPreventLostChanges() throws Exception {
        String id = createdId(BAR);
        String renamed = BAR.replace("Revenue by region", "Revenue per region").replace("\"type\"", "\"version\": 0, \"type\"");

        mvc.perform(put("/charts/{id}", id).with(alice()).contentType(MediaType.APPLICATION_JSON).content(renamed))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Revenue per region"))
                .andExpect(jsonPath("$.version").value(1));

        // Someone still holding version 0 cannot overwrite the newer chart
        mvc.perform(put("/charts/{id}", id).with(alice()).contentType(MediaType.APPLICATION_JSON).content(renamed))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("This chart was changed somewhere else. Reload it and make your changes again."));
    }

    @Test
    void deletingAChart() throws Exception {
        String id = createdId(BAR);
        mvc.perform(delete("/charts/{id}", id).with(alice())).andExpect(status().isNoContent());
        mvc.perform(get("/charts/{id}", id).with(alice())).andExpect(status().isNotFound());
    }

    @Test
    void deletedDataSourceRemovesItsChartsOnlyForThatOwner() throws Exception {
        createdId(BAR);
        createdId(BAR.replace("Revenue by region", "Second chart"));
        repository.save(new Chart("bob", SALES, "Bob's chart", Chart.Type.KPI, "{\"measures\":[{\"aggregation\":\"COUNT\"}]}"));

        String event = """
                {"eventId": "e1", "type": "DataSourceDeleted", "dataSourceId": "%s", "ownerId": "alice", "data": {}}"""
                .formatted(SALES);
        events.onEvent(event);
        events.onEvent(event); // delivered twice: nothing breaks
        events.onEvent("not json");
        events.onEvent("{\"type\": \"DataSourceReady\", \"dataSourceId\": \"%s\", \"ownerId\": \"bob\"}".formatted(SALES));

        assertThat(repository.findAll()).extracting(Chart::getOwnerId).containsExactly("bob");
    }
}
