package com.analytics.dashboard.share;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Drill-down on a shared dashboard. The viewer sends only the groups they clicked; the request is
 * built here from the chart's own drill-down path, so a viewer can follow that path and nothing
 * else (no other columns, numbers or filters of the owner's data). The same rules as the app's
 * charts/drill.js.
 */
public final class Drill {

    public static final int MAX_DEPTH = 3;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Map<String, String> FINER = Map.of("YEAR", "QUARTER", "QUARTER", "MONTH", "MONTH", "DAY", "WEEK", "DAY");

    private Drill() {
    }

    /** The levels a chart can be shown at: its own grouping, then each drill-down step. */
    static List<JsonNode> levels(JsonNode config) {
        List<JsonNode> levels = new ArrayList<>();
        JsonNode dimension = config.path("dimension");
        if (!dimension.isObject()) {
            return levels;
        }
        levels.add(dimension);
        JsonNode drill = config.path("drill");
        if (drill.isArray() && !drill.isEmpty()) {
            drill.forEach(levels::add);
        } else {
            String granularity = dimension.path("granularity").asString(null);
            while (granularity != null && FINER.containsKey(granularity)) {
                granularity = FINER.get(granularity);
                ObjectNode finer = JSON.createObjectNode();
                finer.put("column", dimension.path("column").asString());
                finer.put("granularity", granularity);
                levels.add(finer);
            }
        }
        return levels;
    }

    /**
     * The chart's request after clicking through {@code path} (one clicked group per level).
     *
     * @throws ResponseStatusException 400 when the path is longer than the chart allows
     */
    public static JsonNode apply(JsonNode config, List<JsonNode> path) {
        if (path == null || path.isEmpty()) {
            return config;
        }
        List<JsonNode> levels = levels(config);
        if (path.size() >= levels.size() || path.size() > MAX_DEPTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This chart cannot be drilled down that far.");
        }
        if (!config.isObject()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This chart cannot be drilled down.");
        }
        ObjectNode request = (ObjectNode) config.deepCopy();
        ArrayNode filters = JSON.createArrayNode();
        config.path("filters").forEach(filters::add);
        for (int i = 0; i < path.size(); i++) {
            JsonNode value = path.get(i);
            if (value != null && !value.isValueNode()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A clicked group must be a single value.");
            }
            filters.addAll(filtersFor(levels.get(i), value));
        }
        request.set("filters", filters);
        JsonNode next = levels.get(path.size());
        request.set("dimension", next);
        if (request.path("breakdown").path("column").asString("").equals(next.path("column").asString())) {
            request.putNull("breakdown");
        }
        return request;
    }

    /** The filters that keep only the clicked group: a period for dates, otherwise the value itself. */
    static List<JsonNode> filtersFor(JsonNode level, JsonNode value) {
        String column = level.path("column").asString();
        String granularity = level.path("granularity").asString(null);
        List<JsonNode> filters = new ArrayList<>();
        if (value == null || value.isNull()) {
            filters.add(filter(column, "IS_NULL", null));
        } else if (granularity != null && value.isString() && value.asString().matches("\\d{4}-\\d{2}-\\d{2}.*")) {
            LocalDate start = LocalDate.parse(value.asString().substring(0, 10));
            filters.add(filter(column, "GTE", start.toString()));
            filters.add(filter(column, "LT", end(start, granularity).toString()));
        } else {
            filters.add(filter(column, "EQ", value.isNumber() ? value.numberValue().toString() : value.asString()));
        }
        return filters;
    }

    static LocalDate end(LocalDate start, String granularity) {
        return switch (granularity) {
            case "YEAR" -> start.plusYears(1);
            case "QUARTER" -> start.plusMonths(3);
            case "MONTH" -> start.plusMonths(1);
            case "WEEK" -> start.plusWeeks(1);
            default -> start.plusDays(1);
        };
    }

    private static JsonNode filter(String column, String operator, String value) {
        ObjectNode filter = JSON.createObjectNode();
        filter.put("column", column);
        filter.put("operator", operator);
        if (value != null) {
            filter.put("value", value);
        }
        return filter;
    }
}
