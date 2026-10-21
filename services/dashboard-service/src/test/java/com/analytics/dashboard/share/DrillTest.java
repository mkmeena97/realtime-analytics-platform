package com.analytics.dashboard.share;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DrillTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static JsonNode json(String text) {
        return JSON.readTree(text);
    }

    private static final JsonNode REGIONS = json("""
            {"dimension": {"column": "region"}, "measures": [{"column": "revenue", "aggregation": "SUM"}],
             "filters": [{"column": "year", "operator": "EQ", "value": "2026"}],
             "breakdown": {"column": "city"},
             "drill": [{"column": "city"}, {"column": "store"}]}""");

    @Test
    void clickingAGroupShowsItByTheNextColumn() {
        JsonNode request = Drill.apply(REGIONS, List.of(json("\"North\"")));
        assertThat(request.path("dimension").path("column").asString()).isEqualTo("city");
        assertThat(request.path("filters").toString())
                .isEqualTo("[{\"column\":\"year\",\"operator\":\"EQ\",\"value\":\"2026\"},{\"column\":\"region\",\"operator\":\"EQ\",\"value\":\"North\"}]");
        assertThat(request.path("breakdown").isNull()).isTrue(); // split by the same column it now groups by

        JsonNode deeper = Drill.apply(REGIONS, List.of(json("\"North\""), json("null")));
        assertThat(deeper.path("dimension").path("column").asString()).isEqualTo("store");
        assertThat(deeper.path("filters").get(2).toString()).isEqualTo("{\"column\":\"city\",\"operator\":\"IS_NULL\"}");
        assertThat(Drill.apply(REGIONS, List.of())).isSameAs(REGIONS);
    }

    @Test
    void periodsDrillIntoFinerPeriods() {
        JsonNode byYear = json("{\"dimension\": {\"column\": \"day\", \"granularity\": \"YEAR\"}, \"measures\": [{\"aggregation\": \"COUNT\"}]}");
        assertThat(Drill.levels(byYear)).extracting(l -> l.path("granularity").asString())
                .containsExactly("YEAR", "QUARTER", "MONTH", "DAY");
        JsonNode quarter = Drill.apply(byYear, List.of(json("\"2026-01-01\"")));
        assertThat(quarter.path("dimension").path("granularity").asString()).isEqualTo("QUARTER");
        assertThat(quarter.path("filters").toString()).isEqualTo(
                "[{\"column\":\"day\",\"operator\":\"GTE\",\"value\":\"2026-01-01\"},{\"column\":\"day\",\"operator\":\"LT\",\"value\":\"2027-01-01\"}]");
        JsonNode month = Drill.apply(byYear, List.of(json("\"2026-01-01\""), json("\"2026-04-01 00:00:00\"")));
        assertThat(month.path("filters").get(3).path("value").asString()).isEqualTo("2026-07-01");
    }

    @Test
    void viewersCannotGoBeyondTheChartsPath() {
        assertThatThrownBy(() -> Drill.apply(REGIONS, List.of(json("\"N\""), json("\"C\""), json("\"S\""))))
                .isInstanceOf(ResponseStatusException.class);
        JsonNode flat = json("{\"dimension\": {\"column\": \"region\"}, \"measures\": [{\"aggregation\": \"COUNT\"}]}");
        assertThatThrownBy(() -> Drill.apply(flat, List.of(json("\"North\"")))).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> Drill.apply(REGIONS, List.of(json("{\"column\": \"secret\"}"))))
                .isInstanceOf(ResponseStatusException.class);
    }
}
