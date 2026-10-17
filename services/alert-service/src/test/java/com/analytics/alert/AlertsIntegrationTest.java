package com.analytics.alert;

import com.analytics.alert.check.DataSourceEventsListener;
import com.analytics.alert.check.MetricClient;
import com.analytics.alert.history.AlertEvent;
import com.analytics.alert.history.AlertEventRepository;
import com.analytics.alert.notify.EmailSender;
import com.analytics.alert.notify.OutboxRepository;
import com.analytics.alert.rule.AlertRule;
import com.analytics.alert.rule.AlertRuleRepository;
import com.analytics.common.datasource.DataSourceClient;
import com.analytics.common.datasource.SourceInfo;
import com.jayway.jsonpath.JsonPath;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "ALERTS_DB_PASSWORD=unused-testcontainers-provides-it",
        "spring.kafka.listener.auto-startup=false",
        "spring.kafka.admin.auto-create=false",
        "app.outbox.relay-enabled=false",
        "app.alerts.email-interval-ms=3600000",
        "management.tracing.sampling.probability=0",
        "management.otlp.metrics.export.enabled=false"
})
@Import(PostgresTestConfiguration.class)
class AlertsIntegrationTest {

    private static final UUID SALES = UUID.fromString("cccccccc-0000-0000-0000-000000000001");

    @Autowired
    WebApplicationContext context;
    @Autowired
    AlertRuleRepository rules;
    @Autowired
    AlertEventRepository events;
    @Autowired
    OutboxRepository outbox;
    @Autowired
    DataSourceEventsListener listener;
    @Autowired
    EmailSender emails;

    @MockitoBean
    DataSourceClient dataSources;
    @MockitoBean
    MetricClient metrics;
    @MockitoBean
    JavaMailSender mail;

    MockMvc mvc;
    final AtomicReference<Double> value = new AtomicReference<>(0.0);

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        outbox.deleteAll();
        rules.deleteAll();
        when(dataSources.get(eq(SALES), any())).thenReturn(new SourceInfo(SALES, "Sales 2026", "READY", 100L, List.of()));
        when(metrics.value(any(AlertRule.class))).thenAnswer(i -> value.get());
        when(metrics.value(anyString(), any(), any(), any(), anyString())).thenAnswer(i -> value.get());
        when(mail.createMimeMessage()).thenAnswer(i -> new MimeMessage((Session) null));
    }

    private static JwtRequestPostProcessor user(String id, String role) {
        return jwt().jwt(t -> t.subject(id).claim("email", id + "@example.com").claim("roles", List.of(role)))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private static String rule(String condition, double threshold, int cooldown) {
        return """
                {"name": "Revenue watch", "dataSourceId": "%s", "column": "revenue", "aggregation": "SUM",
                 "filters": [{"column": "region", "operator": "EQ", "value": "North"}],
                 "condition": "%s", "threshold": %s, "cooldownMinutes": %d}
                """.formatted(SALES, condition, threshold, cooldown);
    }

    private ResultActions create(String body) throws Exception {
        return mvc.perform(post("/alerts/rules").with(user("alice", "ANALYST"))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private UUID created(String body) throws Exception {
        return UUID.fromString(JsonPath.read(create(body).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id"));
    }

    private void dataChanged() {
        listener.onEvent("""
                {"type": "DataSourceRefreshed", "dataSourceId": "%s", "ownerId": "alice"}""".formatted(SALES));
    }

    @Test
    void aRuleThatIsAlreadyMetAlertsAtOnceInTheAppAndByEmail() throws Exception {
        value.set(150.0);
        create(rule("ABOVE", 100, 60))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.state").value("TRIGGERED"))
                .andExpect(jsonPath("$.metric").value("Total revenue"))
                .andExpect(jsonPath("$.conditionText").value("above 100"))
                .andExpect(jsonPath("$.emailTo").value("alice@example.com"))
                .andExpect(jsonPath("$.filters[0].value").value("North"));

        mvc.perform(get("/alerts/events").with(user("alice", "VIEWER")))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].message").value("Revenue watch: Total revenue in Sales 2026 is 150, above your limit of 100."))
                .andExpect(jsonPath("$[0].read").value(false))
                .andExpect(jsonPath("$[0].emailStatus").value("PENDING"));
        mvc.perform(get("/alerts/events/unread-count").with(user("alice", "VIEWER"))).andExpect(jsonPath("$.count").value(1));
        assertThat(outbox.findAll()).extracting(e -> e.getEventType()).containsExactly("AlertTriggered");

        emails.sendDue();
        verify(mail).send(any(MimeMessage.class));
        assertThat(events.findAll()).extracting(AlertEvent::getEmailStatus).containsExactly(AlertEvent.EmailStatus.SENT);

        mvc.perform(post("/alerts/events/read").with(user("alice", "VIEWER"))).andExpect(status().isNoContent());
        mvc.perform(get("/alerts/events/unread-count").with(user("alice", "VIEWER"))).andExpect(jsonPath("$.count").value(0));
    }

    @Test
    void dataChangesAreCheckedAndTheCooldownPreventsRepeats() throws Exception {
        value.set(50.0);
        UUID id = created(rule("ABOVE", 100, 60));
        assertThat(rules.findById(id).orElseThrow().getState()).isEqualTo(AlertRule.State.OK);
        assertThat(events.count()).isZero();

        value.set(150.0);
        dataChanged();
        assertThat(events.count()).isEqualTo(1);

        value.set(170.0);
        dataChanged(); // still above, but within the cool-down
        assertThat(events.count()).isEqualTo(1);

        value.set(80.0);
        dataChanged();
        value.set(160.0);
        dataChanged(); // went back below, then above again: a new alert even within the cool-down
        assertThat(events.count()).isEqualTo(2);

        mvc.perform(get("/alerts/rules/{id}/history", id).with(user("alice", "ANALYST")))
                .andExpect(jsonPath("$", hasSize(5)))
                .andExpect(jsonPath("$[0].value").value(50.0))
                .andExpect(jsonPath("$[4].value").value(160.0));
    }

    @Test
    void percentageChangesCompareWithThePreviousCheck() throws Exception {
        value.set(100.0);
        created(rule("INCREASES_BY", 20, 0));
        value.set(110.0);
        dataChanged();
        assertThat(events.count()).isZero();
        value.set(140.0);
        dataChanged();
        assertThat(events.findAll()).extracting(AlertEvent::getMessage)
                .containsExactly("Revenue watch: Total revenue in Sales 2026 rose 27.27% to 140 (from 110).");
    }

    @Test
    void failedEmailsAreRetriedLater() throws Exception {
        value.set(150.0);
        created(rule("ABOVE", 100, 60));
        doThrow(new MailSendException("connection refused")).when(mail).send(any(MimeMessage.class));

        emails.sendDue();
        AlertEvent event = events.findAll().getFirst();
        assertThat(event.getEmailStatus()).isEqualTo(AlertEvent.EmailStatus.PENDING);
        assertThat(event.getEmailAttempts()).isEqualTo(1);

        emails.sendDue(); // not due yet: no second attempt straight away
        verify(mail, times(1)).send(any(MimeMessage.class));
    }

    @Test
    void aNumberThatCannotBeComputedIsRefusedWithTheReason() throws Exception {
        when(metrics.value(anyString(), any(), any(), any(), anyString()))
                .thenThrow(new MetricClient.MetricException("Unknown column \"revenu\".", true));
        create(rule("ABOVE", 100, 60))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("Unknown column \"revenu\"."));
        assertThat(rules.count()).isZero();
    }

    @Test
    void rulesArePrivateAndOnlyEditorsManageThem() throws Exception {
        value.set(10.0);
        UUID id = created(rule("ABOVE", 100, 60));
        mvc.perform(get("/alerts/rules/{id}", id).with(user("bob", "ANALYST"))).andExpect(status().isNotFound());
        mvc.perform(get("/alerts/rules").with(user("bob", "ANALYST"))).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(post("/alerts/rules").with(user("alice", "VIEWER")).contentType(MediaType.APPLICATION_JSON)
                .content(rule("ABOVE", 1, 0))).andExpect(status().isForbidden());
    }

    @Test
    void deletingTheDataSourceRemovesItsRules() throws Exception {
        value.set(10.0);
        created(rule("ABOVE", 100, 60));
        listener.onEvent("""
                {"type": "DataSourceDeleted", "dataSourceId": "%s", "ownerId": "alice"}""".formatted(SALES));
        assertThat(rules.count()).isZero();
    }
}
