package com.analytics.analyticsservice.export;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class ExportWriterTest {

    @Test
    void csvCellsAreQuotedAndNeverRunAsFormulas() {
        assertThat(ExportWriter.Csv.cell(null)).isEmpty();
        assertThat(ExportWriter.Csv.cell(12.5)).isEqualTo("12.5");
        assertThat(ExportWriter.Csv.cell(new BigDecimal("1E+3"))).isEqualTo("1000");
        assertThat(ExportWriter.Csv.cell("North, East")).isEqualTo("\"North, East\"");
        assertThat(ExportWriter.Csv.cell("say \"hi\"")).isEqualTo("\"say \"\"hi\"\"\"");
        assertThat(ExportWriter.Csv.cell("=HYPERLINK(\"x\")")).isEqualTo("\"'=HYPERLINK(\"\"x\"\")\"");
        assertThat(ExportWriter.Csv.cell("+1")).isEqualTo("'+1");
        assertThat(ExportWriter.Csv.cell("@SUM(A1)")).isEqualTo("'@SUM(A1)");
        assertThat(ExportWriter.Csv.cell(LocalDateTime.of(2026, 3, 1, 9, 30))).isEqualTo("2026-03-01 09:30");
    }

    @Test
    void sheetNamesFollowExcelsRules() {
        assertThat(ExportWriter.Xlsx.safeSheetName("Sales [2026]: Q1/Q2")).isEqualTo("Sales  2026   Q1 Q2");
        assertThat(ExportWriter.Xlsx.safeSheetName("A very long name for one data source here")).hasSize(31);
        assertThat(ExportWriter.Xlsx.safeSheetName("  ")).isEqualTo("Data");
    }

    @Test
    void fileNamesDropCharactersWindowsDoesNotAllow() {
        assertThat(ExportController.fileName("Sales: North/South?", ExportFormat.CSV)).matches("Sales NorthSouth \\d{4}-\\d{2}-\\d{2}\\.csv");
        assertThat(ExportController.fileName(" ", ExportFormat.XLSX)).endsWith(".xlsx").startsWith("data ");
    }
}
