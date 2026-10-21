package com.analytics.dashboard.starter;

import com.analytics.common.datasource.SourceInfo;
import com.analytics.common.datasource.SourceInfo.ColumnType;
import com.analytics.dashboard.chart.Chart;
import com.analytics.dashboard.chart.ChartConfig;
import com.analytics.dashboard.chart.ChartConfig.Aggregation;
import com.analytics.dashboard.chart.ChartConfig.Dimension;
import com.analytics.dashboard.chart.ChartConfig.Display;
import com.analytics.dashboard.chart.ChartConfig.GroupSort;
import com.analytics.dashboard.chart.ChartConfig.Measure;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Picks a useful first set of charts for a data source from its columns alone: headline numbers,
 * a trend over time if there is a date, and the biggest groups of a category. Pure logic, no I/O.
 */
public final class StarterCharts {

    /** A chart to create and where it goes on the 12-column grid. */
    public record Planned(String name, Chart.Type type, ChartConfig config, int x, int y, int w, int h) {
    }

    private static final Pattern ID_LIKE = Pattern.compile("(?i)^(id|uuid|guid|key|row|index|#)$|^.*(_id|-id| id)$");
    /** camelCase ids like "customerId"; case-sensitive, so "paid" or "valid" are not ids. */
    private static final Pattern CAMEL_ID = Pattern.compile("^.*[a-z]Id$");
    private static final Pattern GOOD_NUMBER = Pattern.compile(
            "(?i).*(revenue|sales|amount|price|total|cost|profit|value|spend|income|qty|quantity|units|score|duration|weight).*");
    private static final Pattern GOOD_DATE = Pattern.compile("(?i).*(date|day|time|created|month|period|week).*");
    private static final Pattern GOOD_CATEGORY = Pattern.compile(
            "(?i).*(region|category|type|status|country|city|state|segment|channel|product|department|group|class|"
                    + "brand|gender|team|stage|source|plan|level|tier|kind|industry|market).*");
    /** Text that is usually different on every row, so it makes poor groups. */
    private static final Pattern POOR_CATEGORY = Pattern.compile(
            "(?i).*(name|email|mail|description|comment|note|address|url|link|phone|title|message|text|summary).*");

    private StarterCharts() {
    }

    /** Most charts an overview gets; enough to cover the data without becoming a wall of charts. */
    static final int MAX_CHARTS = 16;
    private static final int MAX_NUMBERS = 3;
    private static final int MAX_CATEGORIES = 4;

    public static List<Planned> plan(SourceInfo source) {
        List<SourceInfo.Column> columns = source.columns() == null ? List.of() : source.columns();
        List<SourceInfo.Column> numbers = ranked(columns, StarterCharts::isNumber, GOOD_NUMBER).stream().limit(MAX_NUMBERS).toList();
        Optional<SourceInfo.Column> date = pick(columns, c -> c.type() == ColumnType.DATE || c.type() == ColumnType.TIMESTAMP, GOOD_DATE);
        List<SourceInfo.Column> categories = columns.stream()
                .filter(c -> (c.type() == ColumnType.TEXT || c.type() == ColumnType.BOOLEAN) && !isIdLike(c.name()))
                .filter(c -> categoryRank(c) < 2)
                .sorted((a, b) -> Integer.compare(categoryRank(a), categoryRank(b)))
                .limit(MAX_CATEGORIES)
                .toList();

        Measure rows = new Measure(null, Aggregation.COUNT);
        Optional<SourceInfo.Column> main = numbers.stream().findFirst();
        Measure mainMeasure = main.map(n -> sum(n)).orElse(rows);
        String mainLabel = main.map(n -> "Total " + n.name()).orElse("Number of rows");

        Layout layout = new Layout();

        // 1. Headline numbers.
        List<Planned> kpis = new ArrayList<>();
        kpis.add(kpi("Number of rows", rows));
        main.ifPresent(n -> kpis.add(kpi("Total " + n.name(), sum(n))));
        main.ifPresent(n -> kpis.add(kpi("Average " + n.name(), new Measure(n.name(), Aggregation.AVG))));
        numbers.stream().skip(1).forEach(n -> kpis.add(kpi("Total " + n.name(), sum(n))));
        layout.row(kpis.stream().limit(4).toList(), 3);

        // 2. Over time.
        if (date.isPresent()) {
            Dimension month = new Dimension(date.get().name(), ChartConfig.Granularity.MONTH);
            layout.full(new Planned(mainLabel + " by month", Chart.Type.AREA,
                    config(month, mainMeasure, GroupSort.LABEL_ASC, 200, null, null), 0, 0, 12, 4), 4);
            List<Planned> trends = new ArrayList<>();
            if (main.isPresent()) {
                trends.add(chart("Number of rows by month", Chart.Type.BAR, config(month, rows, GroupSort.LABEL_ASC, 200, null, null)));
            }
            numbers.stream().skip(1).forEach(n -> trends.add(chart("Total " + n.name() + " by month", Chart.Type.LINE,
                    config(month, sum(n), GroupSort.LABEL_ASC, 200, null, null))));
            if (!categories.isEmpty()) {
                SourceInfo.Column split = categories.get(0);
                Display stacked = new Display(null, null, null, false, null, null, true, false, null, null);
                layout.full(new Planned(mainLabel + " by month and " + split.name(), Chart.Type.AREA,
                        new ChartConfig(month, List.of(mainMeasure), List.of(), GroupSort.LABEL_ASC, 200,
                                new ChartConfig.Breakdown(split.name()), 5, stacked), 0, 0, 12, 5), 5);
            }
            layout.pairs(trends, 4);
        }

        // 3. The biggest groups of each category, and how rows are shared between them.
        List<Planned> groups = new ArrayList<>();
        Display horizontal = new Display(null, null, null, false, null, null, false, true, null, null);
        for (SourceInfo.Column c : categories) {
            Dimension by = new Dimension(c.name(), null);
            // Clicking a bar or slice shows it by the other categories, e.g. region, then city.
            List<Dimension> drill = categories.stream().filter(o -> o != c).limit(2).map(o -> new Dimension(o.name(), null)).toList();
            groups.add(chart(mainLabel + " by " + c.name(), Chart.Type.BAR,
                    new ChartConfig(by, List.of(mainMeasure), List.of(), GroupSort.VALUE_DESC, 10, null, null, horizontal, drill)));
            groups.add(chart("Share of rows by " + c.name(), Chart.Type.PIE,
                    new ChartConfig(by, List.of(rows), List.of(), GroupSort.VALUE_DESC, 50, null, null, null, drill)));
        }
        layout.pairs(groups, 5);

        // 4. How two numbers relate, and the top groups in detail.
        List<Planned> detail = new ArrayList<>();
        if (numbers.size() >= 2 && !categories.isEmpty()) {
            SourceInfo.Column a = numbers.get(0);
            SourceInfo.Column b = numbers.get(1);
            SourceInfo.Column c = categories.get(0);
            detail.add(chart("Total " + a.name() + " and total " + b.name() + " per " + c.name(), Chart.Type.SCATTER,
                    new ChartConfig(new Dimension(c.name(), null), List.of(sum(a), sum(b)), List.of(), GroupSort.VALUE_DESC, 200,
                            null, null, null)));
        }
        if (!categories.isEmpty()) {
            SourceInfo.Column c = categories.get(0);
            List<Measure> measures = new ArrayList<>();
            measures.add(mainMeasure);
            main.ifPresent(n -> measures.add(new Measure(n.name(), Aggregation.AVG)));
            if (main.isPresent()) {
                measures.add(rows);
            }
            detail.add(chart("Top 10 " + c.name() + " by " + (main.isPresent() ? "total " + main.get().name() : "rows"),
                    Chart.Type.TABLE, new ChartConfig(new Dimension(c.name(), null), measures, List.of(), GroupSort.VALUE_DESC, 10,
                            null, null, null)));
        }
        layout.pairs(detail, 5);

        return layout.planned.stream().limit(MAX_CHARTS).map(StarterCharts::shortName).toList();
    }

    /** Places charts on the 12-column grid from top to bottom: full-width rows and pairs of half-width charts. */
    private static final class Layout {
        final List<Planned> planned = new ArrayList<>();
        int y;

        void row(List<Planned> charts, int h) {
            if (charts.isEmpty()) {
                return;
            }
            int width = 12 / charts.size();
            for (int i = 0; i < charts.size(); i++) {
                Planned c = charts.get(i);
                planned.add(new Planned(c.name(), c.type(), c.config(), i * width, y, width, h));
            }
            y += h;
        }

        void full(Planned chart, int h) {
            planned.add(new Planned(chart.name(), chart.type(), chart.config(), 0, y, 12, h));
            y += h;
        }

        void pairs(List<Planned> charts, int h) {
            for (int i = 0; i < charts.size(); i += 2) {
                if (i + 1 < charts.size()) {
                    row(List.of(charts.get(i), charts.get(i + 1)), h);
                } else {
                    full(charts.get(i), h);
                }
            }
        }
    }

    private static Planned chart(String name, Chart.Type type, ChartConfig config) {
        return new Planned(name, type, config, 0, 0, 12, 4);
    }

    private static Measure sum(SourceInfo.Column column) {
        return new Measure(column.name(), Aggregation.SUM);
    }

    private static List<SourceInfo.Column> ranked(List<SourceInfo.Column> columns,
                                                  java.util.function.Predicate<SourceInfo.Column> kind, Pattern preferred) {
        List<SourceInfo.Column> matching = columns.stream().filter(kind).toList();
        List<SourceInfo.Column> result = new ArrayList<>(matching.stream().filter(c -> preferred.matcher(c.name()).matches()).toList());
        matching.stream().filter(c -> !result.contains(c)).forEach(result::add);
        return result;
    }

    private static Planned kpi(String name, Measure measure) {
        return new Planned(name, Chart.Type.KPI, new ChartConfig(null, List.of(measure), List.of(), null, null, null, null, null),
                0, 0, 4, 3);
    }

    private static ChartConfig config(Dimension dimension, Measure measure, GroupSort sort, int limit,
                                      ChartConfig.Breakdown breakdown, Display display) {
        return new ChartConfig(dimension, List.of(measure), List.of(), sort, limit, breakdown, null, display);
    }

    private static boolean isNumber(SourceInfo.Column c) {
        return (c.type() == ColumnType.INTEGER || c.type() == ColumnType.DECIMAL) && !isIdLike(c.name())
                && !c.name().toLowerCase(Locale.ROOT).matches(".*(year|zip|postcode|pin|code|phone).*");
    }

    static boolean isIdLike(String name) {
        return ID_LIKE.matcher(name).matches() || CAMEL_ID.matcher(name).matches();
    }

    /** 0: a typical category name, 1: some other text, 2: text that is probably unique per row. */
    private static int categoryRank(SourceInfo.Column c) {
        if (c.type() == ColumnType.BOOLEAN || GOOD_CATEGORY.matcher(c.name()).matches()) {
            return 0;
        }
        return POOR_CATEGORY.matcher(c.name()).matches() ? 2 : 1;
    }

    private static Optional<SourceInfo.Column> pick(List<SourceInfo.Column> columns,
                                                    java.util.function.Predicate<SourceInfo.Column> kind, Pattern preferred) {
        List<SourceInfo.Column> matching = columns.stream().filter(kind).toList();
        return matching.stream().filter(c -> preferred.matcher(c.name()).matches()).findFirst()
                .or(() -> matching.stream().findFirst());
    }

    private static Planned shortName(Planned p) {
        String name = p.name().length() > 200 ? p.name().substring(0, 200) : p.name();
        return new Planned(name, p.type(), p.config(), p.x(), p.y(), p.w(), p.h());
    }
}
