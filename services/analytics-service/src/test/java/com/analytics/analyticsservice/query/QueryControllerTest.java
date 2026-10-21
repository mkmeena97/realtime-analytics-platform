package com.analytics.analyticsservice.query;

import com.analytics.common.datasource.DataSourceClient;
import com.analytics.common.datasource.SourceInfo;
import com.analytics.common.datasource.SourceInfo.Column;
import com.analytics.common.datasource.SourceInfo.ColumnType;
import com.analytics.common.storage.StorageLayout;
import com.analytics.common.web.NotFoundException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;

import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "management.tracing.sampling.probability=0",
        "management.otlp.metrics.export.enabled=false"
})
class QueryControllerTest {

    private static final String OWNER = "alice";
    private static final UUID SOURCE = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final List<Column> COLUMNS = List.of(
            new Column("order_id", ColumnType.INTEGER),
            new Column("region", ColumnType.TEXT),
            new Column("revenue", ColumnType.DECIMAL),
            new Column("day", ColumnType.DATE),
            new Column("delivered", ColumnType.BOOLEAN));

    private static final Path storage = createStorageDir();

    private static Path createStorageDir() {
        try {
            return Files.createTempDirectory("analytics-test-storage");
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry registry) {
        registry.add("app.storage.base-dir", storage::toString);
    }

    @BeforeAll
    static void writeParquet() throws Exception {
        Path parquet = StorageLayout.dataFile(storage, OWNER, SOURCE);
        Files.createDirectories(parquet.getParent());
        String regions = "['North', 'South', 'East', 'West']";
        try (Connection c = DriverManager.getConnection("jdbc:duckdb:"); Statement s = c.createStatement()) {
            // 100 rows: order_id 1..100, region cycles N/S/E/W, revenue = id * 10.5, row 7 has no region
            s.execute("COPY (SELECT i::BIGINT AS order_id, "
                    + "CASE WHEN i = 7 THEN NULL ELSE " + regions + "[(i % 4) + 1] END AS region, "
                    + "i * 10.5 AS revenue, DATE '2026-01-01' + (i::INTEGER) AS day, i % 2 = 0 AS delivered "
                    + "FROM range(1, 101) t(i)) TO '" + parquet.toString().replace('\\', '/') + "' (FORMAT PARQUET)");
        }
    }

    @Autowired
    WebApplicationContext context;

    @MockitoBean
    DataSourceClient sources;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        when(sources.get(eq(SOURCE), any())).thenReturn(new SourceInfo(SOURCE, "Sales", "READY", 100L, COLUMNS));
    }

    private static JwtRequestPostProcessor alice() {
        return jwt().jwt(token -> token.subject(OWNER).claim("roles", List.of("VIEWER")));
    }

    private ResultActions query(UUID source, String body) throws Exception {
        return mvc.perform(post("/analytics/sources/{id}/rows", source)
                .with(alice())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    @Test
    void firstPageInFileOrder() throws Exception {
        query(SOURCE, "{\"page\": 0, \"size\": 3}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sourceName").value("Sales"))
                .andExpect(jsonPath("$.totalRows").value(100))
                .andExpect(jsonPath("$.sourceRows").value(100))
                .andExpect(jsonPath("$.columns[*].name").value(contains("order_id", "region", "revenue", "day", "delivered")))
                .andExpect(jsonPath("$.rows", hasSize(3)))
                .andExpect(jsonPath("$.rows[0][0]").value(1))
                .andExpect(jsonPath("$.rows[0][1]").value("South"))
                .andExpect(jsonPath("$.rows[0][2]").value(10.5))
                .andExpect(jsonPath("$.rows[0][3]").value("2026-01-02"))
                .andExpect(jsonPath("$.rows[0][4]").value(false));
    }

    @Test
    void laterPagesContinueWhereThePreviousEnded() throws Exception {
        query(SOURCE, "{\"page\": 3, \"size\": 30}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows", hasSize(10)))
                .andExpect(jsonPath("$.rows[0][0]").value(91));
    }

    @Test
    void sortingPutsEmptyValuesLast() throws Exception {
        query(SOURCE, "{\"page\": 0, \"size\": 100, \"sort\": [{\"column\": \"region\", \"direction\": \"DESC\"}]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[0][1]").value("West"))
                .andExpect(jsonPath("$.rows[99][0]").value(7));
        query(SOURCE, "{\"page\": 0, \"size\": 2, \"sort\": [{\"column\": \"revenue\", \"direction\": \"DESC\"}]}")
                .andExpect(jsonPath("$.rows[0][0]").value(100))
                .andExpect(jsonPath("$.rows[1][0]").value(99));
    }

    @Test
    void searchMatchesAnyColumnCaseInsensitively() throws Exception {
        query(SOURCE, "{\"page\": 0, \"size\": 50, \"search\": \"nORth\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRows").value(25));
        query(SOURCE, "{\"page\": 0, \"size\": 50, \"search\": \"2026-04-10\"}")
                .andExpect(jsonPath("$.totalRows").value(1))
                .andExpect(jsonPath("$.rows[0][0]").value(99));
    }

    @Test
    void filtersCombineAndCountOnlyMatchingRows() throws Exception {
        String body = """
                {"page": 0, "size": 50, "filters": [
                  {"column": "region", "operator": "IN", "values": ["North", "South"]},
                  {"column": "revenue", "operator": "GTE", "value": "500"},
                  {"column": "delivered", "operator": "EQ", "value": "true"},
                  {"column": "day", "operator": "LT", "value": "2026-03-01"}
                ]}""";
        // revenue >= 500 and day before March 1 leave ids 48..58; delivered keeps the even ones;
        // North/South (id % 4 is 0 or 1) then leaves the multiples of 4: 48, 52, 56
        query(SOURCE, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRows").value(3))
                .andExpect(jsonPath("$.rows[*][0]").value(contains(48, 52, 56)));
    }

    @Test
    void emptyValuesCanBeFound() throws Exception {
        query(SOURCE, "{\"page\": 0, \"size\": 10, \"filters\": [{\"column\": \"region\", \"operator\": \"IS_NULL\"}]}")
                .andExpect(jsonPath("$.totalRows").value(1))
                .andExpect(jsonPath("$.rows[0][0]").value(7));
    }

    @Test
    void injectionAttemptsAreHarmless() throws Exception {
        query(SOURCE, "{\"page\": 0, \"size\": 10, \"search\": \"'); SELECT * FROM read_csv('/etc/passwd'); --\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRows").value(0));
        query(SOURCE, "{\"page\": 0, \"size\": 10, \"sort\": [{\"column\": \"region\\\" ; DROP\", \"direction\": \"ASC\"}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Unknown sort column \"region\" ; DROP\"."));
    }

    @Test
    void badValuesAndOversizedPagesAreRejected() throws Exception {
        query(SOURCE, "{\"page\": 0, \"size\": 10, \"filters\": [{\"column\": \"revenue\", \"operator\": \"GT\", \"value\": \"lots\"}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("\"lots\" is not a valid number for column \"revenue\"."));
        query(SOURCE, "{\"page\": 0, \"size\": 10000}").andExpect(status().isBadRequest());
    }

    @Test
    void anotherUsersSourceIsNotFound() throws Exception {
        UUID other = UUID.randomUUID();
        when(sources.get(eq(other), any())).thenThrow(new NotFoundException("Data source not found."));
        query(other, "{\"page\": 0, \"size\": 10}").andExpect(status().isNotFound());
    }

    @Test
    void sourceStillProcessingIsAConflict() throws Exception {
        UUID pending = UUID.randomUUID();
        when(sources.get(eq(pending), any())).thenReturn(new SourceInfo(pending, "Big", "PENDING", null, List.of()));
        query(pending, "{\"page\": 0, \"size\": 10}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("This data source is still being processed. Try again in a moment."));
    }

    @Test
    void missingDataFileIsReportedClearly() throws Exception {
        UUID gone = UUID.randomUUID();
        when(sources.get(eq(gone), any())).thenReturn(new SourceInfo(gone, "Gone", "READY", 5L, COLUMNS));
        query(gone, "{\"page\": 0, \"size\": 10}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("The data for this source is missing. Delete it and upload the file again."));
    }

    @Test
    void requestWithoutTokenIsRejected() throws Exception {
        mvc.perform(post("/analytics/sources/{id}/rows", SOURCE)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"page\": 0, \"size\": 10}"))
                .andExpect(status().isUnauthorized());
    }

    // ---------- Aggregations for charts ----------

    private ResultActions aggregate(String body) throws Exception {
        return mvc.perform(post("/analytics/sources/{id}/aggregate", SOURCE)
                .with(alice())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    @Test
    void servicesCanAggregateForTheOwnerButPeopleCannotUseTheInternalEndpoint() throws Exception {
        when(sources.getForOwner(eq(SOURCE), eq(OWNER), any())).thenReturn(new SourceInfo(SOURCE, "Sales", "READY", 100L, COLUMNS));
        String body = "{\"measures\": [{\"aggregation\": \"COUNT\"}]}";

        mvc.perform(post("/internal/sources/{id}/aggregate", SOURCE).param("owner", OWNER)
                        .with(jwt().jwt(t -> t.subject("svc").claim("roles", List.of("SERVICE")))
                                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_SERVICE")))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[0][0]").isNumber());

        mvc.perform(post("/internal/sources/{id}/aggregate", SOURCE).param("owner", OWNER)
                        .with(alice()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
    }

    @Test
    void splittingIntoSeriesKeepsTheLargestAndCombinesTheRestIntoOther() throws Exception {
        // Even orders are North or East, odd ones South, West or no region.
        aggregate("""
                {"dimension": {"column": "delivered"}, "breakdown": {"column": "region"}, "breakdownLimit": 2,
                 "measures": [{"aggregation": "COUNT"}], "sort": "LABEL_ASC",
                 "display": {"stacked": true}}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.breakdown.column").value("region"))
                .andExpect(jsonPath("$.totalGroups").value(2))
                .andExpect(jsonPath("$.rows", hasSize(3)))
                .andExpect(jsonPath("$.rows[0]").value(contains(false, "Other", 50)))
                .andExpect(jsonPath("$.rows[1]").value(contains(true, "East", 25)))
                .andExpect(jsonPath("$.rows[2]").value(contains(true, "North", 25)));
    }

    @Test
    void seriesSplitsNeedOneValueAndADifferentColumn() throws Exception {
        aggregate("""
                {"dimension": {"column": "region"}, "breakdown": {"column": "delivered"},
                 "measures": [{"aggregation": "COUNT"}, {"column": "revenue", "aggregation": "SUM"}]}""")
                .andExpect(status().isBadRequest());
        aggregate("""
                {"dimension": {"column": "region"}, "breakdown": {"column": "region"},
                 "measures": [{"aggregation": "COUNT"}]}""")
                .andExpect(status().isBadRequest());
    }

    @Test
    void sumPerRegionSortedByValueWithEmptyRegionAsItsOwnGroup() throws Exception {
        aggregate("""
                {"dimension": {"column": "region"},
                 "measures": [{"column": "revenue", "aggregation": "SUM"}]}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dimension.column").value("region"))
                .andExpect(jsonPath("$.measures[0].label").value("Total revenue"))
                .andExpect(jsonPath("$.totalGroups").value(5))
                .andExpect(jsonPath("$.truncated").value(false))
                .andExpect(jsonPath("$.rows[*][0]").value(contains("North", "West", "East", "South", null)))
                .andExpect(jsonPath("$.rows[0][1]").value(13650.0))
                .andExpect(jsonPath("$.rows[1][1]").value(13314.0))
                .andExpect(jsonPath("$.rows[4][1]").value(73.5));
    }

    @Test
    void datesAreBucketedByMonthInTimeOrder() throws Exception {
        aggregate("""
                {"dimension": {"column": "day", "granularity": "MONTH"},
                 "measures": [{"aggregation": "COUNT"}], "sort": "LABEL_ASC"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.measures[0].label").value("Number of rows"))
                .andExpect(jsonPath("$.rows[*][0]").value(contains("2026-01-01", "2026-02-01", "2026-03-01", "2026-04-01")))
                .andExpect(jsonPath("$.rows[*][1]").value(contains(30, 28, 31, 11)));
    }

    @Test
    void withoutADimensionTheResultIsOneRowOfTotals() throws Exception {
        aggregate("""
                {"measures": [{"column": "revenue", "aggregation": "SUM"},
                              {"column": "revenue", "aggregation": "AVG"},
                              {"aggregation": "COUNT"}]}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dimension").doesNotExist())
                .andExpect(jsonPath("$.totalGroups").value(1))
                .andExpect(jsonPath("$.rows", hasSize(1)))
                .andExpect(jsonPath("$.rows[0][0]").value(53025.0))
                .andExpect(jsonPath("$.rows[0][1]").value(530.25))
                .andExpect(jsonPath("$.rows[0][2]").value(100));
    }

    @Test
    void filtersApplyToAggregations() throws Exception {
        aggregate("""
                {"measures": [{"aggregation": "COUNT"}],
                 "filters": [{"column": "delivered", "operator": "EQ", "value": "true"}]}""")
                .andExpect(jsonPath("$.rows[0][0]").value(50));
    }

    @Test
    void tooManyGroupsAreCappedAndReported() throws Exception {
        aggregate("""
                {"dimension": {"column": "order_id"}, "measures": [{"column": "revenue", "aggregation": "MAX"}],
                 "limit": 10}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows", hasSize(10)))
                .andExpect(jsonPath("$.totalGroups").value(100))
                .andExpect(jsonPath("$.truncated").value(true))
                .andExpect(jsonPath("$.rows[0][0]").value(100));
    }

    @Test
    void aggregationsMustSuitTheColumn() throws Exception {
        aggregate("""
                {"dimension": {"column": "region"}, "measures": [{"column": "region", "aggregation": "SUM"}]}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("You can only add up number columns, and \"region\" is text."));
        aggregate("""
                {"dimension": {"column": "region", "granularity": "MONTH"}, "measures": [{"aggregation": "COUNT"}]}""")
                .andExpect(status().isBadRequest());
        aggregate("""
                {"measures": [{"aggregation": "SUM"}]}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Choose a column to add up."));
        aggregate("""
                {"dimension": {"column": "missing"}, "measures": [{"aggregation": "COUNT"}]}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Unknown column \"missing\"."));
        aggregate("{\"measures\": []}").andExpect(status().isBadRequest());
    }

    private ResultActions export(String path, String format, String body) throws Exception {
        return mvc.perform(post("/analytics/sources/{id}/" + path, SOURCE).param("format", format).with(alice())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void theTableDownloadsAsCsvWithItsFiltersAndSort() throws Exception {
        byte[] body = export("rows/export", "csv", """
                {"filters": [{"column": "region", "operator": "EQ", "value": "North"}],
                 "sort": [{"column": "order_id", "direction": "DESC"}]}""")
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/csv"))
                .andExpect(header().string("X-Export-Rows", "25"))
                .andExpect(header().string("X-Export-Truncated", "false"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("Sales ")))
                .andReturn().getResponse().getContentAsByteArray();
        String text = new String(body, StandardCharsets.UTF_8);
        assertThat(text).startsWith("\uFEFForder_id,region,revenue,day,delivered\r\n100,North,1050.0,2026-04-11,true\r\n");
        assertThat(text.split("\r\n")).hasSize(26);
    }

    @Test
    void theTableDownloadsAsExcelWithRealDates() throws Exception {
        byte[] body = export("rows/export", "xlsx", "{}")
                .andExpect(status().isOk())
                .andExpect(header().string("X-Export-Rows", "100"))
                .andReturn().getResponse().getContentAsByteArray();
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(body))) {
            Sheet sheet = workbook.getSheet("Sales");
            assertThat(sheet.getLastRowNum()).isEqualTo(100);
            assertThat(sheet.getRow(0).getCell(1).getStringCellValue()).isEqualTo("region");
            assertThat(sheet.getRow(1).getCell(0).getNumericCellValue()).isEqualTo(1.0);
            assertThat(DateUtil.isCellDateFormatted(sheet.getRow(1).getCell(3))).isTrue();
            assertThat(sheet.getRow(1).getCell(3).getLocalDateTimeCellValue().toLocalDate()).isEqualTo("2026-01-02");
            assertThat(sheet.getRow(7).getCell(1)).isNull(); // row 7 has no region
        }
    }

    @Test
    void aChartsDataDownloadsWithItsLabels() throws Exception {
        String text = export("aggregate/export", "csv", """
                {"dimension": {"column": "region"}, "measures": [{"column": "revenue", "aggregation": "SUM"}], "sort": "LABEL_ASC"}""")
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String[] lines = text.substring(1).split("\r\n");
        assertThat(lines[0]).startsWith("region,");
        assertThat(lines).anyMatch(line -> line.startsWith("North,"));
        export("aggregate/export", "pdf", "{\"measures\": [{\"aggregation\": \"COUNT\"}]}").andExpect(status().isBadRequest());
    }

    @Autowired
    com.analytics.analyticsservice.export.ExportController exports;

    @Test
    void zzDirectCallShowsAnyError() throws Exception {
        org.springframework.security.oauth2.jwt.Jwt token = org.springframework.security.oauth2.jwt.Jwt.withTokenValue("t")
                .header("alg", "none").subject(OWNER).claim("roles", List.of("VIEWER")).build();
        var request = tools.jackson.databind.json.JsonMapper.builder().build().readValue(
                "{\"dimension\": {\"column\": \"region\"}, \"measures\": [{\"column\": \"revenue\", \"aggregation\": \"SUM\"}]}",
                AggregateRequest.class);
        var response = exports.aggregate(SOURCE, "csv", null, request, token);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        try (var in = response.getBody().getInputStream()) {
            assertThat(new String(in.readAllBytes(), StandardCharsets.UTF_8)).contains("North");
        }
    }
}
