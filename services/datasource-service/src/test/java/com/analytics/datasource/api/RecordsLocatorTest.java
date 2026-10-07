package com.analytics.datasource.api;

import com.analytics.datasource.ingest.IngestionException;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecordsLocatorTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private static JsonNode json(String text) {
        return MAPPER.readTree(text);
    }

    @Test
    void suggestsTheLargestListOfObjects() {
        JsonNode root = json("""
                {"meta": {"tags": [{"a": 1}]}, "data": {"items": [{"id": 1}, {"id": 2}]}, "names": ["x", "y", "z"]}""");
        assertThat(RecordsLocator.suggest(root)).isEqualTo("data.items");
        assertThat(RecordsLocator.suggest(json("[{\"id\": 1}]"))).isEmpty();
        assertThat(RecordsLocator.suggest(json("{\"total\": 3}"))).isNull();
    }

    @Test
    void followsNamesAndListPositions() {
        JsonNode root = json("{\"results\": [{\"rows\": [{\"v\": 1}]}]}");
        assertThat(RecordsLocator.locate(root, "results.0.rows").get(0).get("v").asInt()).isEqualTo(1);
        assertThat(RecordsLocator.locate(root, "")).isSameAs(root);
    }

    @Test
    void aWrongPathExplainsAndSuggests() {
        JsonNode root = json("{\"data\": {\"items\": [{\"id\": 1}]}}");
        assertThatThrownBy(() -> RecordsLocator.locate(root, "data.rows"))
                .isInstanceOf(IngestionException.class)
                .hasMessageContaining("\"data.rows\"")
                .hasMessageContaining("Try \"data.items\"");
    }

    @Test
    void pathSyntaxIsChecked() {
        assertThat(RecordsLocator.PATH.matcher("data.items").matches()).isTrue();
        assertThat(RecordsLocator.PATH.matcher("").matches()).isTrue();
        assertThat(RecordsLocator.PATH.matcher("data..items").matches()).isFalse();
        assertThat(RecordsLocator.PATH.matcher("$[0].x").matches()).isFalse();
    }
}
