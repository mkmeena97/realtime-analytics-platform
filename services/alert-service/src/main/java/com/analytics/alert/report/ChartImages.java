package com.analytics.alert.report;

import org.jfree.chart.ChartFactory;
import org.jfree.chart.ChartUtils;
import org.jfree.chart.JFreeChart;
import org.jfree.chart.axis.CategoryAxis;
import org.jfree.chart.axis.CategoryLabelPositions;
import org.jfree.chart.axis.NumberAxis;
import org.jfree.chart.axis.NumberTickUnit;
import org.jfree.chart.axis.ValueAxis;
import org.jfree.chart.block.BlockBorder;
import org.jfree.chart.labels.StandardPieSectionLabelGenerator;
import org.jfree.chart.plot.CategoryPlot;
import org.jfree.chart.plot.PiePlot;
import org.jfree.chart.plot.PlotOrientation;
import org.jfree.chart.plot.XYPlot;
import org.jfree.chart.renderer.AreaRendererEndType;
import org.jfree.chart.renderer.category.AreaRenderer;
import org.jfree.chart.renderer.category.BarRenderer;
import org.jfree.chart.renderer.category.CategoryItemRenderer;
import org.jfree.chart.renderer.category.LineAndShapeRenderer;
import org.jfree.chart.renderer.category.StandardBarPainter;
import org.jfree.chart.renderer.xy.XYItemRenderer;
import org.jfree.chart.title.LegendTitle;
import org.jfree.chart.ui.RectangleEdge;
import org.jfree.chart.ui.RectangleInsets;
import org.jfree.data.category.DefaultCategoryDataset;
import org.jfree.data.general.DatasetUtils;
import org.jfree.data.Range;
import org.jfree.data.general.DefaultPieDataset;
import org.jfree.data.xy.XYSeries;
import org.jfree.data.xy.XYSeriesCollection;
import tools.jackson.databind.JsonNode;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.geom.Ellipse2D;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Draws a chart as a PNG for an email, following the app's chart rules: the same colour order, a
 * colour follows its series name, small slices and series fold into a grey "Other", a legend
 * whenever there are two or more series, thin lines and a recessive grid. Drawn at twice the size
 * shown, so it stays sharp on high-density screens.
 */
public final class ChartImages {

    /** Size the image is shown at in the email, in CSS pixels. */
    public static final int WIDTH = 600;
    public static final int HEIGHT = 300;

    static final Color[] PALETTE = {
            new Color(0x2a78d6), new Color(0xeb6834), new Color(0x1baf7a), new Color(0xeda100),
            new Color(0xe87ba4), new Color(0x008300), new Color(0x4a3aa7), new Color(0xe34948)};
    static final Color OTHER = new Color(0xa3a29b);
    private static final Color INK = new Color(0x4F5B6B);
    private static final Color MUTED = new Color(0x7A8595);
    private static final Color GRID = new Color(0xE6EAF0);
    private static final String OTHER_LABEL = "Other";
    private static final int MAX_SLICES = 7;
    private static final Font TICK = new Font(Font.SANS_SERIF, Font.PLAIN, 11);
    private static final Font LABEL = new Font(Font.SANS_SERIF, Font.PLAIN, 12);

    private ChartImages() {
    }

    /** Chart types drawn as images; KPI cards and tables are written as HTML instead. */
    public static boolean isImage(String type) {
        return switch (type) {
            case "BAR", "LINE", "AREA", "PIE", "SCATTER" -> true;
            default -> false;
        };
    }

    /** @return the PNG, or null when there is nothing to draw (no rows) */
    public static byte[] png(String type, JsonNode config, JsonNode result) {
        return png(type, config, result, 2);
    }

    /** @param scale 2 for emails (sharp on high-density screens), 1 for a small preview */
    static byte[] png(String type, JsonNode config, JsonNode result, int scale) {
        JsonNode rows = result.path("rows");
        if (!rows.isArray() || rows.isEmpty()) {
            return null;
        }
        JsonNode display = config.path("display");
        JFreeChart chart = switch (type) {
            case "PIE" -> pie(result, display);
            case "SCATTER" -> scatter(result, display);
            default -> category(type, result, display);
        };
        if (chart == null) {
            return null;
        }
        chart.setBackgroundPaint(Color.WHITE);
        chart.setPadding(new RectangleInsets(4, 4, 4, 8));
        LegendTitle legend = chart.getLegend();
        if (legend != null) {
            legend.setFrame(BlockBorder.NONE);
            legend.setItemFont(LABEL);
            legend.setItemPaint(INK);
            legend.setPosition(RectangleEdge.TOP);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ChartUtils.writeScaledChartAsPNG(out, chart, WIDTH, HEIGHT, scale, scale);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    // ---------- Bar, line and area ----------

    record Series(List<String> groups, Map<String, Map<String, Double>> values) {
    }

    /** One map of group → value per series, in the order they are drawn. */
    static Series series(JsonNode result) {
        JsonNode dimension = result.path("dimension");
        List<String> groups = new ArrayList<>();
        Map<String, Map<String, Double>> values = new LinkedHashMap<>();
        boolean split = result.hasNonNull("breakdown") && !result.path("breakdown").isMissingNode();
        if (split) {
            JsonNode breakdown = result.path("breakdown");
            TreeSet<String> names = new TreeSet<>(Comparator.comparing((String s) -> s.equals(OTHER_LABEL)).thenComparing(s -> s));
            for (JsonNode row : result.path("rows")) {
                names.add(ReportFormat.label(row.get(1), breakdown));
            }
            names.forEach(name -> values.put(name, new LinkedHashMap<>()));
            for (JsonNode row : result.path("rows")) {
                String group = ReportFormat.label(row.get(0), dimension);
                if (!groups.contains(group)) {
                    groups.add(group);
                }
                values.get(ReportFormat.label(row.get(1), breakdown)).put(group, number(row.get(2)));
            }
        } else {
            JsonNode measures = result.path("measures");
            for (JsonNode measure : measures) {
                values.put(measure.path("label").asString("Value"), new LinkedHashMap<>());
            }
            List<String> names = new ArrayList<>(values.keySet());
            for (JsonNode row : result.path("rows")) {
                String group = ReportFormat.label(row.get(0), dimension);
                groups.add(group);
                for (int i = 0; i < names.size(); i++) {
                    values.get(names.get(i)).put(group, number(row.get(i + 1)));
                }
            }
        }
        return new Series(groups, values);
    }

    private static JFreeChart category(String type, JsonNode result, JsonNode display) {
        if (result.path("dimension").isNull() || result.path("dimension").isMissingNode()) {
            return null;
        }
        Series series = series(result);
        DefaultCategoryDataset dataset = new DefaultCategoryDataset();
        series.values().forEach((name, byGroup) -> {
            for (String group : series.groups()) {
                dataset.addValue(byGroup.get(group), name, group);
            }
        });
        boolean stacked = display.path("stacked").asBoolean(false) && series.values().size() > 1;
        boolean horizontal = type.equals("BAR") && display.path("horizontal").asBoolean(false);
        boolean legend = showLegend(series.values().size(), display);
        String categoryTitle = display.path("categoryAxisTitle").asString(null);
        String valueTitle = display.path("valueAxisTitle").asString(null);
        PlotOrientation orientation = horizontal ? PlotOrientation.HORIZONTAL : PlotOrientation.VERTICAL;
        JFreeChart chart = switch (type) {
            case "LINE" -> ChartFactory.createLineChart(null, categoryTitle, valueTitle, dataset, orientation, legend, false, false);
            case "AREA" -> stacked
                    ? ChartFactory.createStackedAreaChart(null, categoryTitle, valueTitle, dataset, orientation, legend, false, false)
                    : ChartFactory.createAreaChart(null, categoryTitle, valueTitle, dataset, orientation, legend, false, false);
            default -> stacked
                    ? ChartFactory.createStackedBarChart(null, categoryTitle, valueTitle, dataset, orientation, legend, false, false)
                    : ChartFactory.createBarChart(null, categoryTitle, valueTitle, dataset, orientation, legend, false, false);
        };
        CategoryPlot plot = chart.getCategoryPlot();
        stylePlotBackground(plot);
        plot.setDomainGridlinesVisible(false);
        plot.setRangeGridlinePaint(GRID);
        plot.setRangeGridlineStroke(new BasicStroke(1f));

        CategoryAxis categories = plot.getDomainAxis();
        styleAxis(categories);
        categories.setCategoryMargin(type.equals("BAR") ? 0.25 : 0);
        categories.setLowerMargin(0.01);
        categories.setUpperMargin(0.01);
        categories.setMaximumCategoryLabelLines(2);
        if (!horizontal && series.groups().size() > 8) {
            categories.setCategoryLabelPositions(CategoryLabelPositions.UP_45);
        }
        NumberAxis values = (NumberAxis) plot.getRangeAxis();
        styleAxis(values);
        values.setNumberFormatOverride(ReportFormat.axisFormat(display));
        values.setAxisLineVisible(false);
        Range range = stacked ? DatasetUtils.findStackedRangeBounds(dataset) : DatasetUtils.findRangeBounds(dataset);
        fewTicks(values, range);

        CategoryItemRenderer renderer = plot.getRenderer();
        List<String> names = new ArrayList<>(series.values().keySet());
        for (int i = 0; i < names.size(); i++) {
            renderer.setSeriesPaint(i, colour(names.get(i), i, names.size(), display));
        }
        if (renderer instanceof BarRenderer bars) {
            bars.setBarPainter(new StandardBarPainter());
            bars.setShadowVisible(false);
            bars.setDrawBarOutline(false);
            bars.setItemMargin(0.04);
            bars.setMaximumBarWidth(0.12);
        } else if (renderer instanceof LineAndShapeRenderer lines) {
            for (int i = 0; i < names.size(); i++) {
                lines.setSeriesStroke(i, new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                lines.setSeriesShape(i, new Ellipse2D.Double(-3, -3, 6, 6));
            }
            lines.setDefaultShapesVisible(series.groups().size() <= 31);
        } else if (renderer instanceof AreaRenderer area) {
            area.setEndType(AreaRendererEndType.LEVEL);
            plot.setForegroundAlpha(stacked ? 0.9f : 0.6f);
        }
        return chart;
    }

    // ---------- Pie ----------

    @SuppressWarnings("unchecked")
    private static JFreeChart pie(JsonNode result, JsonNode display) {
        JsonNode dimension = result.path("dimension");
        record Slice(String name, double value) {
        }
        List<Slice> slices = new ArrayList<>();
        for (JsonNode row : result.path("rows")) {
            Double value = number(row.get(1));
            if (value != null && value > 0) {
                slices.add(new Slice(ReportFormat.label(row.get(0), dimension), value));
            }
        }
        if (slices.isEmpty()) {
            return null;
        }
        slices.sort(Comparator.comparingDouble(Slice::value).reversed());
        DefaultPieDataset<String> dataset = new DefaultPieDataset<>();
        if (slices.size() <= MAX_SLICES + 1) {
            slices.forEach(s -> dataset.setValue(s.name(), s.value()));
        } else {
            slices.subList(0, MAX_SLICES).forEach(s -> dataset.setValue(s.name(), s.value()));
            dataset.setValue(OTHER_LABEL, slices.subList(MAX_SLICES, slices.size()).stream().mapToDouble(Slice::value).sum());
        }
        JFreeChart chart = ChartFactory.createPieChart(null, dataset, true, false, false);
        PiePlot<String> plot = (PiePlot<String>) chart.getPlot();
        plot.setBackgroundPaint(Color.WHITE);
        plot.setOutlineVisible(false);
        plot.setShadowPaint(null);
        plot.setSectionOutlinesVisible(true);
        plot.setDefaultSectionOutlinePaint(Color.WHITE);
        plot.setDefaultSectionOutlineStroke(new BasicStroke(2f));
        plot.setLabelFont(TICK);
        plot.setLabelPaint(INK);
        plot.setLabelBackgroundPaint(null);
        plot.setLabelOutlinePaint(null);
        plot.setLabelShadowPaint(null);
        plot.setLabelLinkPaint(MUTED);
        boolean showValues = display.path("showValues").asBoolean(false);
        plot.setLabelGenerator(showValues
                ? new StandardPieSectionLabelGenerator("{0}: {1}", ReportFormat.axisFormat(display), java.text.NumberFormat.getPercentInstance())
                : new StandardPieSectionLabelGenerator("{0}: {2}"));
        int i = 0;
        for (Object key : dataset.getKeys()) {
            String name = (String) key;
            plot.setSectionPaint(name, name.equals(OTHER_LABEL) ? OTHER : PALETTE[i++ % PALETTE.length]);
        }
        return chart;
    }

    // ---------- Scatter ----------

    private static JFreeChart scatter(JsonNode result, JsonNode display) {
        JsonNode measures = result.path("measures");
        if (measures.size() < 2) {
            return null;
        }
        XYSeries points = new XYSeries(measures.get(0).path("label").asString("x") + " and "
                + measures.get(1).path("label").asString("y"), false, true);
        for (JsonNode row : result.path("rows")) {
            Double x = number(row.get(1));
            Double y = number(row.get(2));
            if (x != null && y != null) {
                points.add(x, y);
            }
        }
        if (points.isEmpty()) {
            return null;
        }
        JFreeChart chart = ChartFactory.createScatterPlot(null, measures.get(0).path("label").asString(""),
                measures.get(1).path("label").asString(""), new XYSeriesCollection(points), PlotOrientation.VERTICAL,
                false, false, false);
        XYPlot plot = chart.getXYPlot();
        stylePlotBackground(plot);
        plot.setDomainGridlinePaint(GRID);
        plot.setRangeGridlinePaint(GRID);
        for (ValueAxis axis : List.of(plot.getDomainAxis(), plot.getRangeAxis())) {
            styleAxis(axis);
            ((NumberAxis) axis).setNumberFormatOverride(ReportFormat.axisFormat(display));
            ((NumberAxis) axis).setAutoRangeIncludesZero(false);
        }
        fewTicks((NumberAxis) plot.getDomainAxis(), points.getMinX() == points.getMaxX() ? null : new Range(points.getMinX(), points.getMaxX()));
        fewTicks((NumberAxis) plot.getRangeAxis(), points.getMinY() == points.getMaxY() ? null : new Range(points.getMinY(), points.getMaxY()));
        XYItemRenderer renderer = plot.getRenderer();
        renderer.setSeriesPaint(0, colour("", 0, 1, display));
        renderer.setSeriesShape(0, new Ellipse2D.Double(-4, -4, 8, 8));
        return chart;
    }

    // ---------- Shared ----------

    private static void stylePlotBackground(org.jfree.chart.plot.Plot plot) {
        plot.setBackgroundPaint(Color.WHITE);
        plot.setOutlineVisible(false);
        plot.setInsets(new RectangleInsets(8, 4, 4, 8));
    }

    private static void styleAxis(org.jfree.chart.axis.Axis axis) {
        axis.setTickLabelFont(TICK);
        axis.setTickLabelPaint(MUTED);
        axis.setLabelFont(LABEL);
        axis.setLabelPaint(INK);
        axis.setAxisLinePaint(GRID);
        axis.setTickMarksVisible(false);
    }

    /** About five round steps (1, 2, 2.5 or 5 times a power of ten) instead of one every few pixels. */
    static void fewTicks(NumberAxis axis, Range range) {
        if (range == null) {
            return;
        }
        double span = Math.max(Math.abs(range.getUpperBound()), Math.abs(range.getLowerBound()));
        if (range.getLowerBound() < 0 && range.getUpperBound() > 0) {
            span = range.getLength();
        } else if (!axis.getAutoRangeIncludesZero()) {
            span = range.getLength();
        }
        if (!(span > 0) || Double.isInfinite(span)) {
            return;
        }
        axis.setTickUnit(new NumberTickUnit(niceStep(span / 5)), false, false);
    }

    static double niceStep(double raw) {
        double power = Math.pow(10, Math.floor(Math.log10(raw)));
        for (double factor : new double[]{1, 2, 2.5, 5, 10}) {
            if (raw <= factor * power) {
                return factor * power;
            }
        }
        return 10 * power;
    }

    private static boolean showLegend(int seriesCount, JsonNode display) {
        String mode = display.path("legend").asString("AUTO");
        return switch (mode) {
            case "SHOW" -> true;
            case "HIDE" -> false;
            default -> seriesCount > 1;
        };
    }

    /** A series' colour: "Other" is grey; a single series may have a chosen colour. */
    static Color colour(String name, int index, int count, JsonNode display) {
        if (name.equals(OTHER_LABEL)) {
            return OTHER;
        }
        JsonNode chosen = display.get("colorIndex");
        if (count == 1 && chosen != null && chosen.isInt() && chosen.asInt() >= 0 && chosen.asInt() < PALETTE.length) {
            return PALETTE[chosen.asInt()];
        }
        return PALETTE[index % PALETTE.length];
    }

    static Double number(JsonNode node) {
        return node == null || !node.isNumber() ? null : node.asDouble();
    }
}
