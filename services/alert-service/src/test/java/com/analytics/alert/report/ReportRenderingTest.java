package com.analytics.alert.report;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class ReportRenderingTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G'};

    private static JsonNode json(String text) {
        return JSON.readTree(text);
    }

    @Test
    void numbersAndLabelsReadLikeTheApp() {
        JsonNode month = json("{\"column\": \"day\", \"type\": \"DATE\", \"granularity\": \"MONTH\"}");
        assertThat(ReportFormat.label(json("\"2026-03-01\""), month)).isEqualTo("Mar 2026");
        assertThat(ReportFormat.label(json("\"2026-04-01\""), json("{\"type\": \"DATE\", \"granularity\": \"QUARTER\"}"))).isEqualTo("Q2 2026");
        assertThat(ReportFormat.label(json("null"), month)).isEqualTo("(empty)");
        assertThat(ReportFormat.number(12500.456, json("{}"), false)).isEqualTo("12,500.46");
        assertThat(ReportFormat.number(12500.0, json("{}"), true)).isEqualTo("12.5K");
        assertThat(ReportFormat.number(0.255, json("{\"numberFormat\": \"PERCENT\"}"), false)).isEqualTo("25.5%");
        assertThat(ReportFormat.number(1200.0, json("{\"numberFormat\": \"CURRENCY\", \"currency\": \"USD\"}"), false)).isEqualTo("$1,200.00");
        assertThat(ReportFormat.number(3.0, json("{\"decimals\": 1}"), false)).isEqualTo("3.0");
        assertThat(ReportFormat.number(null, json("{}"), false)).isEqualTo("—");
        assertThat(ReportFormat.number(5000.0, json("{}"), true)).isEqualTo("5K"); // axes use the short form from 1,000
        assertThat(ReportFormat.number(5000.0, json("{}"), false)).isEqualTo("5,000");
        assertThat(ChartImages.niceStep(13_240)).isEqualTo(20_000);
        assertThat(ChartImages.niceStep(2_100)).isEqualTo(2_500);
        assertThat(ChartImages.niceStep(0.7)).isEqualTo(1);
    }

    @Test
    void chartsAreDrawnAsPictures() {
        JsonNode byRegion = json("""
                {"dimension": {"column": "region", "type": "VARCHAR"},
                 "measures": [{"column": "revenue", "aggregation": "SUM", "label": "Total revenue"}],
                 "rows": [["North", 120], ["South", 80], [null, 5]]}""");
        for (String type : new String[]{"BAR", "LINE", "AREA", "PIE"}) {
            assertThat(ChartImages.png(type, json("{\"display\": {}}"), byRegion)).as(type).startsWith(PNG);
        }
        JsonNode split = json("""
                {"dimension": {"column": "day", "type": "DATE", "granularity": "MONTH"},
                 "measures": [{"column": "revenue", "aggregation": "SUM", "label": "Total revenue"}],
                 "breakdown": {"column": "region", "type": "VARCHAR"},
                 "rows": [["2026-01-01", "North", 10], ["2026-01-01", "Other", 4], ["2026-02-01", "South", 7]]}""");
        assertThat(ChartImages.png("BAR", json("{\"display\": {\"stacked\": true, \"horizontal\": true}}"), split)).startsWith(PNG);
        JsonNode scatter = json("""
                {"dimension": {"column": "region", "type": "VARCHAR"},
                 "measures": [{"label": "Total revenue"}, {"label": "Total units"}],
                 "rows": [["North", 120, 4], ["South", 80, 9]]}""");
        assertThat(ChartImages.png("SCATTER", json("{}"), scatter)).startsWith(PNG);
        assertThat(ChartImages.png("BAR", json("{}"), json("{\"rows\": []}"))).isNull();
    }

    @Test
    void seriesFollowTheirNameWithOtherLast() {
        JsonNode split = json("""
                {"dimension": {"column": "day", "type": "DATE", "granularity": "MONTH"},
                 "breakdown": {"column": "region", "type": "VARCHAR"},
                 "rows": [["2026-01-01", "Other", 4], ["2026-01-01", "West", 10], ["2026-02-01", "East", 7]]}""");
        assertThat(ChartImages.series(split).values().keySet()).containsExactly("East", "West", "Other");
        assertThat(ChartImages.series(split).groups()).containsExactly("Jan 2026", "Feb 2026");
        assertThat(ChartImages.colour("Other", 2, 3, json("{}"))).isEqualTo(ChartImages.OTHER);
        assertThat(ChartImages.colour("Total", 0, 1, json("{\"colorIndex\": 2}"))).isEqualTo(ChartImages.PALETTE[2]);
    }
}
