package com.analytics.analyticsservice.query;

import com.analytics.analyticsservice.query.TableRequest.Direction;
import com.analytics.analyticsservice.query.TableRequest.Filter;
import com.analytics.analyticsservice.query.TableRequest.Operator;
import com.analytics.analyticsservice.query.TableRequest.Sort;
import com.analytics.analyticsservice.source.SourceInfo.Column;
import com.analytics.analyticsservice.source.SourceInfo.ColumnType;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TableQueryBuilderTest {

    private static final Path FILE = Path.of("/data/owner/source/data.parquet");
    private static final List<Column> COLUMNS = List.of(
            new Column("region", ColumnType.TEXT),
            new Column("amount", ColumnType.DECIMAL),
            new Column("qty", ColumnType.INTEGER),
            new Column("day", ColumnType.DATE),
            new Column("at", ColumnType.TIMESTAMP),
            new Column("paid", ColumnType.BOOLEAN),
            new Column("say \"hi\"", ColumnType.TEXT));

    private static TableRequest request(List<Sort> sort, String search, List<Filter> filters) {
        return new TableRequest(2, 50, sort, search, filters);
    }

    private static Filter filter(String column, Operator op, String value) {
        return new Filter(column, op, value, null);
    }

    @Test
    void plainPageSelectsKnownColumnsWithStableOrderAndPaging() {
        var query = TableQueryBuilder.build(FILE, COLUMNS, request(null, null, null));

        assertThat(query.pageSql()).startsWith("SELECT \"region\", \"amount\"")
                .contains("FROM read_parquet('/data/owner/source/data.parquet', file_row_number = true)")
                .endsWith("ORDER BY file_row_number LIMIT ? OFFSET ?")
                .doesNotContain("WHERE");
        assertThat(query.pageParams()).containsExactly(50L, 100L);
        assertThat(query.countSql()).isEqualTo(
                "SELECT count(*) FROM read_parquet('/data/owner/source/data.parquet', file_row_number = true)");
    }

    @Test
    void quotesInColumnNamesAreEscaped() {
        var query = TableQueryBuilder.build(FILE, COLUMNS,
                request(List.of(new Sort("say \"hi\"", Direction.DESC)), null, null));

        assertThat(query.pageSql()).contains("\"say \"\"hi\"\"\" DESC NULLS LAST, file_row_number");
    }

    @Test
    void valuesAreAlwaysBoundAsParametersNeverWrittenIntoSql() {
        String attack = "x'); DROP TABLE users; --";
        var query = TableQueryBuilder.build(FILE, COLUMNS,
                request(null, attack, List.of(filter("region", Operator.CONTAINS, attack))));

        assertThat(query.countSql()).doesNotContain("DROP").doesNotContain(attack);
        assertThat(query.filterParams()).containsOnly(attack);
        assertThat(query.filterParams()).hasSize(COLUMNS.size() + 1); // search per column + the filter
    }

    @Test
    void unknownColumnsAreRejectedInFiltersAndSorts() {
        assertThatThrownBy(() -> TableQueryBuilder.build(FILE, COLUMNS,
                request(null, null, List.of(filter("region\" OR 1=1 --", Operator.EQ, "x")))))
                .isInstanceOf(InvalidQueryException.class)
                .hasMessageContaining("Unknown column");
        assertThatThrownBy(() -> TableQueryBuilder.build(FILE, COLUMNS,
                request(List.of(new Sort("secret", Direction.ASC)), null, null)))
                .isInstanceOf(InvalidQueryException.class)
                .hasMessageContaining("Unknown sort column");
    }

    @Test
    void operatorsMustSuitTheColumnType() {
        assertThatThrownBy(() -> TableQueryBuilder.build(FILE, COLUMNS,
                request(null, null, List.of(filter("amount", Operator.CONTAINS, "5")))))
                .isInstanceOf(InvalidQueryException.class)
                .hasMessageContaining("cannot be used on decimal column \"amount\"");
        assertThatThrownBy(() -> TableQueryBuilder.build(FILE, COLUMNS,
                request(null, null, List.of(filter("paid", Operator.GT, "true")))))
                .isInstanceOf(InvalidQueryException.class);
    }

    @Test
    void valuesAreValidatedAgainstTheColumnType() {
        assertThatThrownBy(() -> TableQueryBuilder.build(FILE, COLUMNS,
                request(null, null, List.of(filter("qty", Operator.GT, "ten")))))
                .isInstanceOf(InvalidQueryException.class)
                .hasMessage("\"ten\" is not a valid whole number for column \"qty\".");
        assertThatThrownBy(() -> TableQueryBuilder.build(FILE, COLUMNS,
                request(null, null, List.of(filter("day", Operator.LT, "05/01/2026")))))
                .isInstanceOf(InvalidQueryException.class)
                .hasMessageContaining("date (YYYY-MM-DD)");
    }

    @Test
    void comparisonsCastBoundValuesToTheColumnType() {
        var query = TableQueryBuilder.build(FILE, COLUMNS, request(null, null, List.of(
                filter("amount", Operator.GTE, " 100.50 "),
                filter("day", Operator.LT, "2026-05-01"),
                filter("at", Operator.GT, "2026-09-01 10:15"),
                filter("paid", Operator.EQ, "TRUE"),
                new Filter("region", Operator.IN, null, List.of("North", "South")),
                filter("region", Operator.IS_NULL, null))));

        assertThat(query.countSql())
                .contains("\"amount\" >= CAST(? AS DOUBLE)")
                .contains("\"day\" < CAST(? AS DATE)")
                .contains("\"at\" > CAST(? AS TIMESTAMP)")
                .contains("\"paid\" = CAST(? AS BOOLEAN)")
                .contains("\"region\" IN (CAST(? AS VARCHAR), CAST(? AS VARCHAR))")
                .contains("\"region\" IS NULL");
        assertThat(query.filterParams()).containsExactly("100.50", "2026-05-01", "2026-09-01T10:15", "true", "North", "South");
    }

    @Test
    void missingValuesGiveAClearMessage() {
        assertThatThrownBy(() -> TableQueryBuilder.build(FILE, COLUMNS,
                request(null, null, List.of(filter("region", Operator.EQ, " ")))))
                .hasMessage("Give a value to filter \"region\" by.");
        assertThatThrownBy(() -> TableQueryBuilder.build(FILE, COLUMNS,
                request(null, null, List.of(new Filter("region", Operator.IN, null, List.of())))))
                .hasMessageContaining("at least one value");
    }
}
