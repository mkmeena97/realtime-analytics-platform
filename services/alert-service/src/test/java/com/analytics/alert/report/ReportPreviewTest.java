package com.analytics.alert.report;

import com.analytics.alert.report.ReportContent.Block;
import com.analytics.alert.report.ReportContent.Image;
import com.analytics.alert.report.ReportContent.Kpi;
import com.analytics.alert.report.ReportContent.Missing;
import com.analytics.alert.report.ReportContent.Report;
import com.analytics.alert.report.ReportContent.TableBlock;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Writes a sample report email to target/report-preview (CI keeps it as a build artifact), so the
 * look of report emails can be checked by eye.
 */
class ReportPreviewTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void writesASampleReport() throws Exception {
        Path dir = Path.of("target", "report-preview");
        Files.createDirectories(dir);
        JsonNode monthly = JSON.readTree("""
                {"dimension": {"column": "order_date", "type": "DATE", "granularity": "MONTH"},
                 "measures": [{"column": "revenue", "aggregation": "SUM", "label": "Total revenue"}],
                 "rows": [["2026-01-01", 42000], ["2026-02-01", 38500], ["2026-03-01", 51200], ["2026-04-01", 47800],
                          ["2026-05-01", 56300], ["2026-06-01", 61900], ["2026-07-01", 58800], ["2026-08-01", 66400]]}""");
        JsonNode split = JSON.readTree("""
                {"dimension": {"column": "order_date", "type": "DATE", "granularity": "MONTH"},
                 "measures": [{"column": "revenue", "aggregation": "SUM", "label": "Total revenue"}],
                 "breakdown": {"column": "region", "type": "VARCHAR"},
                 "rows": [["2026-01-01", "North", 18000], ["2026-01-01", "South", 14000], ["2026-01-01", "West", 10000],
                          ["2026-02-01", "North", 16000], ["2026-02-01", "South", 12500], ["2026-02-01", "West", 10000],
                          ["2026-03-01", "North", 21000], ["2026-03-01", "South", 17200], ["2026-03-01", "West", 13000]]}""");
        JsonNode regions = JSON.readTree("""
                {"dimension": {"column": "region", "type": "VARCHAR"},
                 "measures": [{"column": "revenue", "aggregation": "SUM", "label": "Total revenue"}],
                 "rows": [["North", 182000], ["South", 141000], ["West", 96000], ["East", 72000], ["Central", 31000],
                          ["Islands", 9000], ["Online", 54000], ["Export", 12000], ["Other", 4000]]}""");
        JsonNode scatter = JSON.readTree("""
                {"dimension": {"column": "product", "type": "VARCHAR"},
                 "measures": [{"label": "Total revenue"}, {"label": "Total units"}],
                 "rows": [["A", 12000, 340], ["B", 8000, 410], ["C", 22000, 520], ["D", 5000, 120], ["E", 15000, 300]]}""");

        List<Block> blocks = new ArrayList<>(List.of(
                new Kpi("Number of orders", "4,812"), new Kpi("Total revenue", "$423,100.00"), new Kpi("Average revenue", "$87.93")));
        Object[][] charts = {
                {"Total revenue by month", "AREA", "{\"display\": {}}", monthly},
                {"Total revenue by month and region", "BAR", "{\"display\": {\"stacked\": true}}", split},
                {"Total revenue by region", "BAR", "{\"display\": {\"horizontal\": true}}", regions},
                {"Share of revenue by region", "PIE", "{\"display\": {}}", regions},
                {"Revenue trend", "LINE", "{\"display\": {\"numberFormat\": \"CURRENCY\", \"currency\": \"USD\"}}", monthly},
                {"Revenue and units per product", "SCATTER", "{\"display\": {}}", scatter},
        };
        StringBuilder index = new StringBuilder();
        int n = 0;
        for (Object[] chart : charts) {
            byte[] png = ChartImages.png((String) chart[1], JSON.readTree((String) chart[2]), (JsonNode) chart[3]);
            assertThat(png).isNotNull();
            String id = "chart-" + n++;
            Files.write(dir.resolve(id + ".png"), png);
            Files.write(dir.resolve("small-" + id + ".png"),
                    ChartImages.png((String) chart[1], JSON.readTree((String) chart[2]), (JsonNode) chart[3], 1));
            blocks.add(new Image((String) chart[0], id, png, "preview"));
        }
        blocks.add(new TableBlock("Top regions", List.of("region", "Total revenue"),
                List.of(List.of("North", "182,000"), List.of("South", "141,000")), true));
        blocks.add(new Missing("Old chart", "The column \"discount\" is no longer in this data source."));

        ReportMailer mailer = new ReportMailer(null, "Analytics <reports@analytics.local>", "http://localhost:5173");
        String html = mailer.html(new Report("Sales 2026 overview", blocks, 0),
                "http://localhost:5173/dashboards/" + UUID.randomUUID(), "Ada Admin", "Numbers for the weekly review.",
                Instant.parse("2026-10-21T03:30:00Z"), ZoneId.of("Asia/Kolkata"));
        Files.writeString(dir.resolve("report.html"), html.replaceAll("cid:(chart-\\d+)", "$1.png"));
        assertThat(html).contains("Sales 2026 overview", "cid:chart-0", "Open the dashboard");

        byte[] pdf = DashboardPdf.render(new Report("Sales 2026 overview", blocks, 0),
                Instant.parse("2026-10-21T03:30:00Z"), ZoneId.of("Asia/Kolkata"));
        Files.write(dir.resolve("dashboard.pdf"), pdf);
        try (var doc = org.apache.pdfbox.Loader.loadPDF(pdf)) {
            assertThat(doc.getNumberOfPages()).isGreaterThan(1);
            assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(doc)).contains("Sales 2026 overview", "$423,100.00");
        }
    }
}
