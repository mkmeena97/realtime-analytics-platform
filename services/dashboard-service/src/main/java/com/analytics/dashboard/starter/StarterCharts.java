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

    public static List<Planned> plan(SourceInfo source) {
        List<SourceInfo.Column> columns = source.columns() == null ? List.of() : source.columns();
        Optional<SourceInfo.Column> number = pick(columns, StarterCharts::isNumber, GOOD_NUMBER);
        Optional<SourceInfo.Column> date = pick(columns, c -> c.type() == ColumnType.DATE || c.type() == ColumnType.TIMESTAMP, GOOD_DATE);
        List<SourceInfo.Column> categories = columns.stream()
                .filter(c -> (c.type() == ColumnType.TEXT || c.type() == ColumnType.BOOLEAN) && !isIdLike(c.name()))
                .sorted((a, b) -> Integer.compare(categoryRank(a), categoryRank(b)))
                .filter(c -> categoryRank(c) < 2)
                .toList();

        Measure rows = new Measure(null, Aggregation.COUNT);
        Measure main = number.map(n -> new Measure(n.name(), Aggregation.SUM)).orElse(rows);
        String mainLabel = number.map(n -> "Total " + n.name()).orElse("Number of rows");

        List<Planned> planned = new ArrayList<>();
        // Headline numbers across the top.
        List<Planned> kpis = new ArrayList<>();
        kpis.add(kpi("Number of rows", rows));
        number.ifPresent(n -> {
            kpis.add(kpi("Total " + n.name(), new Measure(n.name(), Aggregation.SUM)));
            kpis.add(kpi("Average " + n.name(), new Measure(n.name(), Aggregation.AVG)));
        });
        int width = 12 / kpis.size();
        for (int i = 0; i < kpis.size(); i++) {
            Planned k = kpis.get(i);
            planned.add(new Planned(k.name(), k.type(), k.config(), i * width, 0, width, 3));
        }
        int y = 3;

        if (date.isPresent()) {
            SourceInfo.Column d = date.get();
            planned.add(new Planned(mainLabel + " by month", Chart.Type.AREA,
                    config(new Dimension(d.name(), ChartConfig.Granularity.MONTH), main, GroupSort.LABEL_ASC, 200), 0, y, 12, 4));
            y += 4;
        }

        if (!categories.isEmpty()) {
            SourceInfo.Column first = categories.get(0);
            Display horizontal = new Display(null, null, null, false, null, null, false, true, null, null);
            planned.add(new Planned(mainLabel + " by " + first.name(), Chart.Type.BAR,
                    new ChartConfig(new Dimension(first.name(), null), List.of(main), List.of(), GroupSort.VALUE_DESC, 10,
                            null, null, horizontal), 0, y, 6, 5));
            if (categories.size() > 1) {
                SourceInfo.Column second = categories.get(1);
                planned.add(new Planned("Rows by " + second.name(), Chart.Type.PIE,
                        config(new Dimension(second.name(), null), rows, GroupSort.VALUE_DESC, 50), 6, y, 6, 5));
            } else {
                List<Measure> measures = number.isPresent() ? List.of(main, rows) : List.of(rows);
                planned.add(new Planned("Top " + first.name(), Chart.Type.TABLE,
                        new ChartConfig(new Dimension(first.name(), null), measures, List.of(), GroupSort.VALUE_DESC, 10,
                                null, null, null), 6, y, 6, 5));
            }
        }
        return planned.stream().map(StarterCharts::shortName).toList();
    }

    private static Planned kpi(String name, Measure measure) {
        return new Planned(name, Chart.Type.KPI, new ChartConfig(null, List.of(measure), List.of(), null, null, null, null, null),
                0, 0, 4, 3);
    }

    private static ChartConfig config(Dimension dimension, Measure measure, GroupSort sort, int limit) {
        return new ChartConfig(dimension, List.of(measure), List.of(), sort, limit, null, null, null);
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
