package com.analytics.dashboard.starter;

import com.analytics.common.datasource.SourceInfo;
import com.analytics.common.datasource.SourceInfo.Column;
import com.analytics.common.datasource.SourceInfo.ColumnType;
import com.analytics.dashboard.chart.Chart;
import com.analytics.dashboard.chart.ChartConfig;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class StarterChartsTest {

    private static SourceInfo source(Column... columns) {
        return new SourceInfo(UUID.randomUUID(), "Sales", "READY", 100L, List.of(columns));
    }

    private static boolean overlap(StarterCharts.Planned a, StarterCharts.Planned b) {
        return a != b && a.x() < b.x() + b.w() && b.x() < a.x() + a.w() && a.y() < b.y() + b.h() && b.y() < a.y() + a.h();
    }

    @Test
    void salesDataGetsEveryKindOfChartItSupports() {
        List<StarterCharts.Planned> plan = StarterCharts.plan(source(
                new Column("order_id", ColumnType.INTEGER),
                new Column("customer_name", ColumnType.TEXT),
                new Column("region", ColumnType.TEXT),
                new Column("channel", ColumnType.TEXT),
                new Column("revenue", ColumnType.DECIMAL),
                new Column("order_date", ColumnType.DATE)));

        assertThat(plan).extracting(StarterCharts.Planned::name).containsExactly(
                "Number of rows", "Total revenue", "Average revenue",
                "Total revenue by month", "Total revenue by month and region", "Number of rows by month",
                "Total revenue by region", "Share of rows by region",
                "Total revenue by channel", "Share of rows by channel",
                "Top 10 region by total revenue");
        assertThat(plan).extracting(StarterCharts.Planned::type).containsExactly(
                Chart.Type.KPI, Chart.Type.KPI, Chart.Type.KPI,
                Chart.Type.AREA, Chart.Type.AREA, Chart.Type.BAR,
                Chart.Type.BAR, Chart.Type.PIE, Chart.Type.BAR, Chart.Type.PIE,
                Chart.Type.TABLE);

        StarterCharts.Planned stacked = plan.get(4);
        assertThat(stacked.config().breakdown().column()).isEqualTo("region");
        assertThat(stacked.config().display().stacked()).isTrue();
        assertThat(plan.get(3).config().dimension().granularity()).isEqualTo(ChartConfig.Granularity.MONTH);
        assertThat(plan.get(6).config().display().horizontal()).isTrue();

        // Fits the grid without overlaps, every chart within the 12 columns.
        assertThat(plan).allMatch(p -> p.x() >= 0 && p.x() + p.w() <= 12 && p.h() >= 3);
        assertThat(plan).noneMatch(a -> plan.stream().anyMatch(b -> overlap(a, b)));
    }

    @Test
    void twoNumbersAddAComparisonAndMoreHeadlines() {
        List<StarterCharts.Planned> plan = StarterCharts.plan(source(
                new Column("region", ColumnType.TEXT),
                new Column("revenue", ColumnType.DECIMAL),
                new Column("quantity", ColumnType.INTEGER)));

        assertThat(plan).extracting(StarterCharts.Planned::name).containsExactly(
                "Number of rows", "Total revenue", "Average revenue", "Total quantity",
                "Total revenue by region", "Share of rows by region",
                "Total revenue and total quantity per region", "Top 10 region by total revenue");
        assertThat(plan.subList(0, 4)).allMatch(p -> p.w() == 3 && p.y() == 0);
        assertThat(plan.get(6).type()).isEqualTo(Chart.Type.SCATTER);
        assertThat(plan.get(6).config().measures()).hasSize(2);
    }

    @Test
    void idsAndOneOffTextAreNotUsedAsNumbersOrGroups() {
        List<StarterCharts.Planned> plan = StarterCharts.plan(source(
                new Column("customerId", ColumnType.INTEGER),
                new Column("email", ColumnType.TEXT),
                new Column("paid", ColumnType.BOOLEAN)));

        assertThat(plan).extracting(StarterCharts.Planned::name)
                .containsExactly("Number of rows", "Number of rows by paid", "Share of rows by paid", "Top 10 paid by rows");
        assertThat(plan.get(0).w()).isEqualTo(12);
    }

    @Test
    void aSourceWithoutUsefulColumnsStillGetsItsRowCount() {
        assertThat(StarterCharts.plan(source(new Column("id", ColumnType.INTEGER))))
                .extracting(StarterCharts.Planned::name).containsExactly("Number of rows");
    }

    @Test
    void wideSourcesAreCappedSoTheOverviewStaysReadable() {
        List<Column> columns = new java.util.ArrayList<>(List.of(new Column("day", ColumnType.DATE)));
        for (String c : List.of("region", "channel", "segment", "status", "category", "brand")) {
            columns.add(new Column(c, ColumnType.TEXT));
        }
        for (String n : List.of("revenue", "cost", "profit", "units")) {
            columns.add(new Column(n, ColumnType.DECIMAL));
        }
        assertThat(StarterCharts.plan(source(columns.toArray(Column[]::new)))).hasSizeLessThanOrEqualTo(StarterCharts.MAX_CHARTS);
    }
}
