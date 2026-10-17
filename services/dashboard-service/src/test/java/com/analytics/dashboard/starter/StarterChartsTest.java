package com.analytics.dashboard.starter;

import com.analytics.common.datasource.SourceInfo;
import com.analytics.common.datasource.SourceInfo.Column;
import com.analytics.common.datasource.SourceInfo.ColumnType;
import com.analytics.dashboard.chart.Chart;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class StarterChartsTest {

    private static SourceInfo source(Column... columns) {
        return new SourceInfo(UUID.randomUUID(), "Sales", "READY", 100L, List.of(columns));
    }

    @Test
    void salesDataGetsHeadlinesATrendAndTheBiggestGroups() {
        List<StarterCharts.Planned> plan = StarterCharts.plan(source(
                new Column("order_id", ColumnType.INTEGER),
                new Column("customer_name", ColumnType.TEXT),
                new Column("region", ColumnType.TEXT),
                new Column("channel", ColumnType.TEXT),
                new Column("revenue", ColumnType.DECIMAL),
                new Column("order_date", ColumnType.DATE)));

        assertThat(plan).extracting(StarterCharts.Planned::name).containsExactly(
                "Number of rows", "Total revenue", "Average revenue",
                "Total revenue by month", "Total revenue by region", "Rows by channel");
        assertThat(plan).extracting(StarterCharts.Planned::type).containsExactly(
                Chart.Type.KPI, Chart.Type.KPI, Chart.Type.KPI, Chart.Type.AREA, Chart.Type.BAR, Chart.Type.PIE);
        StarterCharts.Planned trend = plan.get(3);
        assertThat(trend.config().dimension().column()).isEqualTo("order_date");
        assertThat(trend.config().dimension().granularity()).isEqualTo(com.analytics.dashboard.chart.ChartConfig.Granularity.MONTH);
        assertThat(plan.get(4).config().display().horizontal()).isTrue();
        // Laid out without overlaps: three headline cards, then the trend, then two side by side.
        assertThat(plan).extracting(p -> p.x() + "," + p.y() + "," + p.w())
                .containsExactly("0,0,4", "4,0,4", "8,0,4", "0,3,12", "0,7,6", "6,7,6");
    }

    @Test
    void idsAndOneOffTextAreNotUsedAsNumbersOrGroups() {
        List<StarterCharts.Planned> plan = StarterCharts.plan(source(
                new Column("customerId", ColumnType.INTEGER),
                new Column("email", ColumnType.TEXT),
                new Column("paid", ColumnType.BOOLEAN)));

        assertThat(plan).extracting(StarterCharts.Planned::name)
                .containsExactly("Number of rows", "Number of rows by paid", "Top paid");
        assertThat(plan.get(0).w()).isEqualTo(12);
    }

    @Test
    void aSourceWithoutUsefulColumnsStillGetsItsRowCount() {
        assertThat(StarterCharts.plan(source(new Column("id", ColumnType.INTEGER))))
                .extracting(StarterCharts.Planned::name).containsExactly("Number of rows");
    }
}
