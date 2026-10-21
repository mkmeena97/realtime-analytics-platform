package com.analytics.alert.report;

import com.analytics.alert.report.ReportDataClient.ReportDataException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Loads a dashboard and each of its charts' data and turns them into report blocks. */
@Component
public class ReportContent {

    private static final Logger log = LoggerFactory.getLogger(ReportContent.class);
    static final int MAX_TABLE_ROWS = 15;

    private final ReportDataClient data;

    public ReportContent(ReportDataClient data) {
        this.data = data;
    }

    /** One chart in the report: a number, a picture, a table, or why it is missing. */
    public sealed interface Block permits Kpi, Image, TableBlock, Missing {
        String title();
    }

    public record Kpi(String title, String value) implements Block {
    }

    public record Image(String title, String contentId, byte[] png, String description) implements Block {
    }

    public record TableBlock(String title, List<String> header, List<List<String>> rows, boolean truncated) implements Block {
    }

    public record Missing(String title, String reason) implements Block {
    }

    public record Report(String dashboardName, List<Block> blocks, int failedBecauseUnavailable) {

        public long missing() {
            return blocks.stream().filter(b -> b instanceof Missing).count();
        }
    }

    /** One chart of a dashboard with its data, or why the data could not be loaded. */
    public record Loaded(String title, String type, JsonNode config, JsonNode result, ReportDataException.Kind problem,
                         String reason) {

        public boolean ok() {
            return result != null;
        }
    }

    /**
     * @throws ReportDataException when the dashboard itself cannot be loaded (NOT_FOUND when deleted)
     */
    public Report build(String ownerId, UUID dashboardId) {
        JsonNode dashboard = data.dashboard(ownerId, dashboardId);
        return report(dashboard.path("name").asString("Dashboard"), load(ownerId, dashboard));
    }

    /** Every chart of a dashboard, top to bottom and left to right as on screen, with its data. */
    public List<Loaded> load(String ownerId, JsonNode dashboard) {
        Map<String, JsonNode> charts = new HashMap<>();
        for (JsonNode chart : dashboard.path("charts")) {
            charts.put(chart.path("id").asString(), chart);
        }
        List<JsonNode> widgets = new ArrayList<>();
        dashboard.path("widgets").forEach(widgets::add);
        widgets.sort(Comparator.comparingInt((JsonNode w) -> w.path("y").asInt()).thenComparingInt(w -> w.path("x").asInt()));

        List<Loaded> loaded = new ArrayList<>();
        for (JsonNode widget : widgets) {
            JsonNode chart = charts.get(widget.path("chartId").asString());
            if (chart == null) {
                continue; // the chart was deleted; the dashboard shows an empty card
            }
            String title = chart.path("name").asString("Chart");
            String type = chart.path("type").asString("BAR");
            JsonNode config = chart.path("config");
            try {
                JsonNode result = data.chartData(ownerId, UUID.fromString(chart.path("dataSourceId").asString()), config);
                loaded.add(new Loaded(title, type, config, result, null, null));
            } catch (ReportDataException e) {
                loaded.add(new Loaded(title, type, config, null, e.kind(), e.getMessage()));
            } catch (RuntimeException e) {
                log.warn("Could not load chart {} for a report", chart.path("id").asString(), e);
                loaded.add(new Loaded(title, type, config, null, ReportDataException.Kind.UNAVAILABLE,
                        "This chart could not be loaded."));
            }
        }
        return loaded;
    }

    /** The charts turned into what an email or PDF shows. */
    public Report report(String dashboardName, List<Loaded> charts) {
        List<Block> blocks = new ArrayList<>();
        int unavailable = 0;
        int index = 0;
        for (Loaded chart : charts) {
            if (!chart.ok()) {
                if (chart.problem() == ReportDataException.Kind.UNAVAILABLE) {
                    unavailable++;
                }
                blocks.add(new Missing(chart.title(), chart.reason()));
                continue;
            }
            try {
                blocks.add(block(chart, index++));
            } catch (RuntimeException e) {
                log.warn("Could not draw chart \"{}\" for a report", chart.title(), e);
                blocks.add(new Missing(chart.title(), "This chart could not be drawn."));
            }
        }
        return new Report(dashboardName, blocks, unavailable);
    }

    private static Block block(Loaded chart, int index) {
        String type = chart.type();
        String title = chart.title();
        JsonNode result = chart.result();
        JsonNode display = chart.config().path("display");
        if (type.equals("KPI")) {
            JsonNode cell = result.path("rows").path(0).path(0);
            return new Kpi(title, ReportFormat.number(cell.isNumber() ? cell.asDouble() : null, display, false));
        }
        if (type.equals("TABLE")) {
            return table(title, result, display);
        }
        if (!ChartImages.isImage(type)) {
            return new Missing(title, "This kind of chart cannot be shown here yet.");
        }
        byte[] png = ChartImages.png(type, chart.config(), result);
        if (png == null) {
            return new Missing(title, "No data to show.");
        }
        return new Image(title, "chart-" + index, png, describe(type, result));
    }

    private static TableBlock table(String title, JsonNode result, JsonNode display) {
        JsonNode dimension = result.path("dimension");
        boolean grouped = !dimension.isNull() && !dimension.isMissingNode();
        boolean split = result.hasNonNull("breakdown");
        List<String> header = new ArrayList<>();
        if (grouped) {
            header.add(dimension.path("column").asString(""));
        }
        if (split) {
            header.add(result.path("breakdown").path("column").asString(""));
            header.add(result.path("measures").path(0).path("label").asString("Value"));
        } else {
            result.path("measures").forEach(m -> header.add(m.path("label").asString("Value")));
        }
        List<List<String>> rows = new ArrayList<>();
        JsonNode all = result.path("rows");
        for (int r = 0; r < Math.min(all.size(), MAX_TABLE_ROWS); r++) {
            JsonNode row = all.get(r);
            List<String> cells = new ArrayList<>();
            for (int c = 0; c < row.size(); c++) {
                JsonNode cell = row.get(c);
                boolean label = (grouped && c == 0) || (split && c == 1);
                JsonNode labelDimension = split && c == 1 ? result.path("breakdown") : dimension;
                cells.add(label ? ReportFormat.label(cell, labelDimension)
                        : ReportFormat.number(cell.isNumber() ? cell.asDouble() : null, display, false));
            }
            rows.add(cells);
        }
        return new TableBlock(title, header, rows, all.size() > MAX_TABLE_ROWS || result.path("truncated").asBoolean(false));
    }

    /** Alternative text for the picture, for people who cannot see it or whose email hides images. */
    private static String describe(String type, JsonNode result) {
        int groups = result.path("rows").size();
        String measure = result.path("measures").path(0).path("label").asString("Value");
        String by = result.path("dimension").path("column").asString("");
        String kind = switch (type) {
            case "PIE" -> "Pie chart";
            case "LINE" -> "Line chart";
            case "AREA" -> "Area chart";
            case "SCATTER" -> "Scatter chart";
            default -> "Bar chart";
        };
        return kind + " of " + measure + (by.isEmpty() ? "" : " by " + by) + ", " + groups + " values";
    }
}
