package com.analytics.alert.report;

import com.analytics.alert.PostgresTestConfiguration;
import com.analytics.alert.report.ReportDataClient.ReportDataException;
import com.analytics.common.datasource.DataSourceClient;
import com.jayway.jsonpath.JsonPath;
import jakarta.mail.Address;
import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "ALERTS_DB_PASSWORD=unused-testcontainers-provides-it",
        "spring.kafka.listener.auto-startup=false",
        "spring.kafka.admin.auto-create=false",
        "app.outbox.relay-enabled=false",
        "app.alerts.email-interval-ms=3600000",
        "app.reports.poll-interval-ms=3600000",
        "management.tracing.sampling.probability=0",
        "management.otlp.metrics.export.enabled=false"
})
@Import(PostgresTestConfiguration.class)
class ReportsIntegrationTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final UUID BOARD = UUID.fromString("dddddddd-0000-0000-0000-000000000001");
    private static final UUID SALES = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
    private static final String BOARD_JSON = """
                {"id": "%s", "name": "Sales overview",
                 "widgets": [{"chartId": "c2", "x": 0, "y": 3, "w": 12, "h": 4}, {"chartId": "c1", "x": 0, "y": 0, "w": 4, "h": 3}],
                 "charts": [
                   {"id": "c1", "name": "Total revenue", "type": "KPI", "dataSourceId": "%s",
                    "config": {"measures": [{"column": "revenue", "aggregation": "SUM"}], "display": {"numberFormat": "CURRENCY", "currency": "USD"}}},
                   {"id": "c2", "name": "Revenue by region", "type": "BAR", "dataSourceId": "%s",
                    "config": {"dimension": {"column": "region"}, "measures": [{"column": "revenue", "aggregation": "SUM"}]}}
                 ]}""".formatted(BOARD, SALES, SALES);

    @Autowired
    WebApplicationContext context;
    @Autowired
    ReportScheduleRepository reports;
    @Autowired
    ReportRunRepository runs;
    @Autowired
    ReportScheduler scheduler;

    @MockitoBean
    DataSourceClient dataSources;
    @MockitoBean
    ReportDataClient data;
    @MockitoBean
    JavaMailSender mail;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        runs.deleteAll();
        reports.deleteAll();
        when(mail.createMimeMessage()).thenAnswer(i -> new MimeMessage((Session) null));
        when(data.dashboard(eq("alice"), eq(BOARD))).thenReturn(JSON.readTree(BOARD_JSON));
        when(data.viewable(eq("bob"), eq(BOARD))).thenReturn(JSON.readTree(
                "{\"ownerId\": \"alice\", \"shared\": true, \"dashboard\": " + BOARD_JSON + "}"));
        when(data.viewable(eq("carol"), eq(BOARD)))
                .thenThrow(new ReportDataException("The dashboard was not found.", ReportDataException.Kind.NOT_FOUND));
        when(data.dashboard(eq("bob"), eq(BOARD)))
                .thenThrow(new ReportDataException("The dashboard was not found.", ReportDataException.Kind.NOT_FOUND));
        when(data.chartData(eq("alice"), eq(SALES), any())).thenAnswer(i -> {
            String config = i.getArgument(2).toString();
            return JSON.readTree(config.contains("dimension")
                    ? """
                      {"dimension": {"column": "region", "type": "VARCHAR"},
                       "measures": [{"column": "revenue", "aggregation": "SUM", "label": "Total revenue"}],
                       "rows": [["North", 1200], ["South", 800]]}"""
                    : """
                      {"dimension": null, "measures": [{"label": "Total revenue"}], "rows": [[2000]]}""");
        });
    }

    private static JwtRequestPostProcessor user(String id, String role) {
        return jwt().jwt(t -> t.subject(id).claim("email", id + "@example.com").claim("name", "Alice Admin")
                        .claim("roles", List.of(role)))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private static String report(String frequency, String extra) {
        return """
                {"dashboardId": "%s", "frequency": "%s", "time": "09:00", "timeZone": "Asia/Kolkata",
                 "recipients": ["Bob@Example.com", "carol@example.com", "bob@example.com"], "note": "Weekly numbers" %s}
                """.formatted(BOARD, frequency, extra);
    }

    private ResultActions create(String user, String body) throws Exception {
        return mvc.perform(post("/reports").with(user(user, "ANALYST")).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private UUID created() throws Exception {
        return UUID.fromString(JsonPath.read(create("alice", report("DAILY", "")).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id"));
    }

    private List<MimeMessage> sent(int count) {
        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mail, times(count)).send(captor.capture());
        return captor.getAllValues();
    }

    /** The decoded text parts of a message, and "image/png" for each embedded picture. */
    private static String html(MimeMessage message) throws Exception {
        message.saveChanges();
        StringBuilder out = new StringBuilder();
        collect(message.getContent(), out);
        return out.toString();
    }

    private static void collect(Object content, StringBuilder out) throws Exception {
        if (content instanceof MimeMultipart multipart) {
            for (int i = 0; i < multipart.getCount(); i++) {
                var part = multipart.getBodyPart(i);
                if (part.isMimeType("image/png")) {
                    out.append("image/png\n");
                } else if (part.isMimeType("application/pdf")) {
                    out.append("application/pdf ").append(part.getFileName()).append('\n');
                } else {
                    collect(part.getContent(), out);
                }
            }
        } else if (content instanceof String text) {
            out.append(text).append('\n');
        }
    }

    @Test
    void aReportIsScheduledForItsNextTime() throws Exception {
        create("alice", report("WEEKLY", ", \"dayOfWeek\": 1"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.dashboardName").value("Sales overview"))
                .andExpect(jsonPath("$.scheduleText").value("Every Monday at 09:00 (Asia/Kolkata)"))
                .andExpect(jsonPath("$.recipients", hasSize(2)))
                .andExpect(jsonPath("$.recipients[0]").value("bob@example.com"))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.nextRunAt").exists());

        create("alice", report("WEEKLY", "")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Choose the day of the week."));
        create("alice", report("DAILY", "").replace("Asia/Kolkata", "Mars/Olympus")).andExpect(status().isBadRequest());
        create("bob", report("DAILY", "")).andExpect(status().isBadRequest());
        create("alice", report("DAILY", "").replace("carol@example.com", "not an email")).andExpect(status().isBadRequest());
        mvc.perform(get("/reports").with(user("bob", "ANALYST"))).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/reports").with(user("alice", "VIEWER"))).andExpect(status().isForbidden());
    }

    @Test
    void aDueReportIsEmailedToEachRecipientOnceWithItsCharts() throws Exception {
        UUID id = created();
        Instant due = reports.findById(id).orElseThrow().getNextRunAt();

        assertThat(scheduler.runDue(due.minusSeconds(60))).isZero();
        assertThat(scheduler.runDue(due)).isEqualTo(1);

        List<MimeMessage> messages = sent(2);
        assertThat(messages).extracting(m -> Arrays.stream(m.getRecipients(Message.RecipientType.TO)).map(Address::toString).toList())
                .containsExactlyInAnyOrder(List.of("bob@example.com"), List.of("carol@example.com"));
        MimeMessage first = messages.getFirst();
        assertThat(first.getSubject()).startsWith("Sales overview report, ");
        assertThat(first.getContent()).isInstanceOf(MimeMultipart.class);
        String body = html(first);
        assertThat(body).contains("Weekly numbers", "Total revenue", "$2,000.00", "Revenue by region", "cid:chart-1",
                "/dashboards/" + BOARD, "Alice Admin");
        assertThat(body.indexOf("Total revenue")).isLessThan(body.indexOf("Revenue by region")); // top of the dashboard first
        assertThat(body).contains("image/png");

        ReportSchedule after = reports.findById(id).orElseThrow();
        assertThat(after.getLastStatus()).isEqualTo(ReportSchedule.Status.SENT);
        assertThat(after.getNextRunAt()).isEqualTo(due.plus(Duration.ofDays(1)));
        assertThat(after.getLeaseUntil()).isNull();

        clearInvocations(mail);
        assertThat(scheduler.runDue(due)).isZero(); // never twice for one time
        verify(mail, never()).send(any(MimeMessage.class));

        mvc.perform(get("/reports/{id}/runs", id).with(user("alice", "ANALYST")))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].status").value("SENT"))
                .andExpect(jsonPath("$[0].recipientCount").value(2))
                .andExpect(jsonPath("$[0].chartCount").value(2))
                .andExpect(jsonPath("$[0].manual").value(false));
    }

    @Test
    void aFailedSendIsTriedAgainSoon() throws Exception {
        UUID id = created();
        Instant due = reports.findById(id).orElseThrow().getNextRunAt();
        doThrow(new MailSendException("connection refused")).when(mail).send(any(MimeMessage.class));

        scheduler.runDue(due);

        ReportSchedule after = reports.findById(id).orElseThrow();
        assertThat(after.getLastStatus()).isEqualTo(ReportSchedule.Status.FAILED);
        assertThat(after.getLastError()).startsWith("The email could not be sent");
        assertThat(after.getNextRunAt()).isEqualTo(due.plus(Duration.ofMinutes(5)));
        assertThat(after.getAttempts()).isEqualTo(1);
    }

    @Test
    void aReportOfADeletedDashboardIsTurnedOff() throws Exception {
        UUID id = created();
        Instant due = reports.findById(id).orElseThrow().getNextRunAt();
        when(data.dashboard(eq("alice"), eq(BOARD)))
                .thenThrow(new ReportDataException("The dashboard was not found.", ReportDataException.Kind.NOT_FOUND));

        scheduler.runDue(due);

        verify(mail, never()).send(any(MimeMessage.class));
        mvc.perform(get("/reports/{id}", id).with(user("alice", "ANALYST")))
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.nextRunAt").doesNotExist())
                .andExpect(jsonPath("$.lastError").value("The dashboard was deleted, so this report was turned off."));
    }

    @Test
    void aTestGoesToTheOwnerOnlyAndSendingToEveryoneIsLimited() throws Exception {
        UUID id = created();

        mvc.perform(post("/reports/{id}/send", id).with(user("alice", "ANALYST")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SENT"))
                .andExpect(jsonPath("$.manual").value(true))
                .andExpect(jsonPath("$.recipientCount").value(1));
        assertThat(sent(1).getFirst().getRecipients(Message.RecipientType.TO)[0].toString()).isEqualTo("alice@example.com");

        mvc.perform(post("/reports/{id}/send", id).param("to", "everyone").with(user("alice", "ANALYST")))
                .andExpect(jsonPath("$.recipientCount").value(2));
        mvc.perform(post("/reports/{id}/send", id).param("to", "everyone").with(user("alice", "ANALYST")))
                .andExpect(status().isTooManyRequests());
        mvc.perform(post("/reports/{id}/send", id).with(user("bob", "ANALYST"))).andExpect(status().isNotFound());
    }

    @Test
    void aReportCanBeChangedAndTurnedOff() throws Exception {
        UUID id = created();
        long version = reports.findById(id).orElseThrow().getVersion();
        String change = report("MONTHLY", ", \"dayOfMonth\": 15, \"enabled\": false, \"version\": " + version);

        mvc.perform(put("/reports/{id}", id).with(user("alice", "ANALYST")).contentType(MediaType.APPLICATION_JSON).content(change))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scheduleText").value("On the 15th of every month at 09:00 (Asia/Kolkata)"))
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.nextRunAt").doesNotExist());
        mvc.perform(put("/reports/{id}", id).with(user("alice", "ANALYST")).contentType(MediaType.APPLICATION_JSON).content(change))
                .andExpect(status().isConflict());
        assertThat(scheduler.runDue(Instant.now().plus(Duration.ofDays(60)))).isZero();
    }

    @Test
    void aReportCanCarryThePdf() throws Exception {
        UUID id = UUID.fromString(JsonPath.read(create("alice", report("DAILY", ", \"attachPdf\": true"))
                .andExpect(jsonPath("$.attachPdf").value(true))
                .andReturn().getResponse().getContentAsString(), "$.id"));
        scheduler.runDue(reports.findById(id).orElseThrow().getNextRunAt());
        assertThat(html(sent(2).getFirst())).containsPattern("application/pdf Sales overview \\d{4}-\\d{2}-\\d{2}\\.pdf");
    }

    @Test
    void anyoneWhoCanOpenADashboardCanDownloadIt() throws Exception {
        byte[] pdf = mvc.perform(get("/reports/dashboards/{id}/export", BOARD).param("format", "pdf").param("zone", "Asia/Kolkata")
                        .with(user("bob", "VIEWER")))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Content-Type", "application/pdf"))
                .andReturn().getResponse().getContentAsByteArray();
        try (var doc = org.apache.pdfbox.Loader.loadPDF(pdf)) {
            String text = new org.apache.pdfbox.text.PDFTextStripper().getText(doc);
            assertThat(text).contains("Sales overview", "Total revenue", "$2,000.00", "Revenue by region", "Page 1 of");
        }

        byte[] xlsx = mvc.perform(get("/reports/dashboards/{id}/export", BOARD).param("format", "xlsx").with(user("bob", "VIEWER")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        try (var workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(xlsx))) {
            var summary = workbook.getSheet("Summary");
            assertThat(summary.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Sales overview");
            assertThat(summary.getRow(4).getCell(0).getStringCellValue()).isEqualTo("Total revenue");
            assertThat(summary.getRow(4).getCell(1).getNumericCellValue()).isEqualTo(2000.0);
            var chart = workbook.getSheet("Revenue by region");
            assertThat(chart.getRow(0).getCell(1).getStringCellValue()).isEqualTo("Total revenue");
            assertThat(chart.getRow(1).getCell(0).getStringCellValue()).isEqualTo("North");
            assertThat(chart.getRow(1).getCell(1).getNumericCellValue()).isEqualTo(1200.0);
        }

        mvc.perform(get("/reports/dashboards/{id}/export", BOARD).with(user("carol", "VIEWER"))).andExpect(status().isNotFound());
        mvc.perform(get("/reports/dashboards/{id}/export", BOARD).param("format", "docx").with(user("bob", "VIEWER")))
                .andExpect(status().isBadRequest());
    }
}
