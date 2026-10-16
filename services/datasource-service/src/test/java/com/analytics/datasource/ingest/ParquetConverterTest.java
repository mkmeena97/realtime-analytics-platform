package com.analytics.datasource.ingest;

import com.analytics.datasource.source.ColumnType;
import com.analytics.datasource.source.DataSource.FileFormat;
import com.analytics.datasource.source.SourceColumn;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ParquetConverterTest {

    @TempDir
    Path workDir;

    private final IngestionProperties limits = new IngestionProperties(1000, 50, 10 * 1024 * 1024, "256MB", 1, true);
    private final ParquetConverter converter = new ParquetConverter(limits);

    @Test
    void csvTypesAreDetectedAndParquetIsWritten() throws Exception {
        Path csv = write("upload.csv", """
                id,name,price,joined,active
                1,Alice,10.50,2026-01-05,true
                2,Bob,7,2026-02-01,false
                3,"Smith, Jane",3.25,2026-03-15,true
                """);

        ParquetConverter.Result result = converter.convert(csv, FileFormat.CSV, null, workDir, workDir.resolve("data.parquet"));

        assertThat(result.rowCount()).isEqualTo(3);
        assertThat(types(result)).containsExactly(
                Map.entry("id", ColumnType.INTEGER),
                Map.entry("name", ColumnType.TEXT),
                Map.entry("price", ColumnType.DECIMAL),
                Map.entry("joined", ColumnType.DATE),
                Map.entry("active", ColumnType.BOOLEAN));
        assertThat(parquetRowCount(workDir.resolve("data.parquet"))).isEqualTo(3);
        assertThat(parquetValue(workDir.resolve("data.parquet"), "SELECT name FROM p WHERE id = 3")).isEqualTo("Smith, Jane");
    }

    @Test
    void semicolonSeparatedCsvIsDetected() throws Exception {
        Path csv = write("upload.csv", "city;population\nDelhi;32941000\nMumbai;21673000\n");

        ParquetConverter.Result result = converter.convert(csv, FileFormat.CSV, null, workDir, workDir.resolve("data.parquet"));

        assertThat(types(result)).containsExactly(Map.entry("city", ColumnType.TEXT), Map.entry("population", ColumnType.INTEGER));
    }

    @Test
    void nestedJsonIsFlattenedIntoColumns() throws Exception {
        Path json = write("upload.json", """
                [
                  {"id": 1, "customer": {"name": "Asha", "city": "Pune"}, "tags": ["new", "vip"], "total": 99.5},
                  {"id": 2, "customer": {"name": "Ravi"}, "total": 12}
                ]
                """);

        ParquetConverter.Result result = converter.convert(json, FileFormat.JSON, null, workDir, workDir.resolve("data.parquet"));

        assertThat(result.rowCount()).isEqualTo(2);
        assertThat(types(result)).containsEntry("id", ColumnType.INTEGER)
                .containsEntry("customer.name", ColumnType.TEXT)
                .containsEntry("customer.city", ColumnType.TEXT)
                .containsEntry("tags", ColumnType.TEXT)
                .containsEntry("total", ColumnType.DECIMAL);
        assertThat(parquetValue(workDir.resolve("data.parquet"), "SELECT \"customer.city\" FROM p WHERE id = 1")).isEqualTo("Pune");
    }

    @Test
    void newlineDelimitedJsonIsAccepted() throws Exception {
        Path json = write("upload.ndjson", "{\"a\": 1}\n{\"a\": 2}\n{\"a\": 3}\n");

        assertThat(converter.convert(json, FileFormat.JSON, null, workDir, workDir.resolve("data.parquet")).rowCount())
                .isEqualTo(3);
    }

    @Test
    void excelSheetIsReadWithTypes() throws Exception {
        Path xlsx = workDir.resolve("upload.xlsx");
        try (XSSFWorkbook workbook = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(xlsx)) {
            workbook.createSheet("Notes").createRow(0).createCell(0).setCellValue("ignore me");
            Sheet sheet = workbook.createSheet("Sales");
            CellStyle dateStyle = workbook.createCellStyle();
            dateStyle.setDataFormat(workbook.getCreationHelper().createDataFormat().getFormat("yyyy-mm-dd"));
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("region");
            header.createCell(1).setCellValue("amount");
            header.createCell(2).setCellValue("day");
            header.createCell(3).setCellValue("closed");
            String[] regions = {"North", "South"};
            for (int i = 0; i < regions.length; i++) {
                Row row = sheet.createRow(i + 1);
                row.createCell(0).setCellValue(regions[i]);
                row.createCell(1).setCellValue(1000.25 * (i + 1));
                var day = row.createCell(2);
                day.setCellValue(LocalDate.of(2026, 4, i + 1));
                day.setCellStyle(dateStyle);
                row.createCell(3).setCellValue(i == 0);
            }
            workbook.write(out);
        }

        ParquetConverter.Result result = converter.convert(xlsx, FileFormat.EXCEL, "Sales", workDir, workDir.resolve("data.parquet"));

        assertThat(result.rowCount()).isEqualTo(2);
        assertThat(types(result)).containsExactly(
                Map.entry("region", ColumnType.TEXT),
                Map.entry("amount", ColumnType.DECIMAL),
                Map.entry("day", ColumnType.DATE),
                Map.entry("closed", ColumnType.BOOLEAN));
    }

    @Test
    void unknownSheetNameListsTheAvailableSheets() throws Exception {
        Path xlsx = workDir.resolve("upload.xlsx");
        try (XSSFWorkbook workbook = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(xlsx)) {
            workbook.createSheet("January").createRow(0).createCell(0).setCellValue("x");
            workbook.write(out);
        }

        assertThatThrownBy(() -> converter.convert(xlsx, FileFormat.EXCEL, "March", workDir, workDir.resolve("data.parquet")))
                .isInstanceOf(IngestionException.class)
                .hasMessageContaining("January");
    }

    @Test
    void sheetWithoutDataRowsFailsAndListsTheOtherSheets() throws Exception {
        Path xlsx = workDir.resolve("upload.xlsx");
        try (XSSFWorkbook workbook = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(xlsx)) {
            workbook.createSheet("Notes").createRow(0).createCell(0).setCellValue("Data is on sheet Q1");
            Sheet q1 = workbook.createSheet("Q1");
            q1.createRow(0).createCell(0).setCellValue("region");
            q1.createRow(1).createCell(0).setCellValue("North");
            workbook.write(out);
        }

        assertThatThrownBy(() -> converter.convert(xlsx, FileFormat.EXCEL, null, workDir, workDir.resolve("data.parquet")))
                .isInstanceOf(IngestionException.class)
                .hasMessage("Sheet \"Notes\" has no data rows. Sheets in this file: Notes, Q1. "
                        + "Type the sheet name in the Sheet box and upload again.");
        assertThat(converter.convert(xlsx, FileFormat.EXCEL, "Q1", workDir, workDir.resolve("data.parquet")).rowCount())
                .isEqualTo(1);
    }

    @Test
    void csvWithOnlyAHeaderFails() throws Exception {
        Path csv = write("upload.csv", "a,b,c\n");

        assertThatThrownBy(() -> converter.convert(csv, FileFormat.CSV, null, workDir, workDir.resolve("data.parquet")))
                .isInstanceOf(IngestionException.class)
                .hasMessage("The file has column names but no data rows.");
    }

    @Test
    void rowLimitIsEnforced() throws Exception {
        var small = new ParquetConverter(new IngestionProperties(2, 50, 1024 * 1024, "256MB", 1, true));
        Path csv = write("upload.csv", "a\n1\n2\n3\n");

        assertThatThrownBy(() -> small.convert(csv, FileFormat.CSV, null, workDir, workDir.resolve("data.parquet")))
                .isInstanceOf(IngestionException.class)
                .hasMessageContaining("more than 2 rows");
    }

    @Test
    void invalidJsonGivesAClearMessage() throws Exception {
        Path json = write("upload.json", "[{\"a\": 1}, {\"a\": ");

        assertThatThrownBy(() -> converter.convert(json, FileFormat.JSON, null, workDir, workDir.resolve("data.parquet")))
                .isInstanceOf(IngestionException.class)
                .hasMessage("The file is not valid JSON.");
    }

    @Test
    void jsonRecordsMustBeObjects() throws Exception {
        Path json = write("upload.json", "[1, 2, 3]");

        assertThatThrownBy(() -> converter.convert(json, FileFormat.JSON, null, workDir, workDir.resolve("data.parquet")))
                .isInstanceOf(IngestionException.class)
                .hasMessageContaining("must be an object");
    }

    @Test
    void sandboxBlocksFilesOutsideTheConversionFolder(@TempDir Path elsewhere) throws Exception {
        Path outside = elsewhere.resolve("secret.csv");
        Files.writeString(outside, "a\n1\n");
        Path conversionDir = Files.createDirectories(workDir.resolve("job"));

        assertThatThrownBy(() -> converter.convert(outside, FileFormat.CSV, null, conversionDir, conversionDir.resolve("data.parquet")))
                .isInstanceOf(IngestionException.class);
    }

    private Path write(String name, String content) throws Exception {
        return Files.writeString(workDir.resolve(name), content, StandardCharsets.UTF_8);
    }

    private static Map<String, ColumnType> types(ParquetConverter.Result result) {
        Map<String, ColumnType> types = new LinkedHashMap<>();
        for (SourceColumn column : result.columns()) {
            types.put(column.getName(), column.getDataType());
        }
        return types;
    }

    private static long parquetRowCount(Path parquet) throws Exception {
        return Long.parseLong(parquetValue(parquet, "SELECT count(*) FROM p"));
    }

    private static String parquetValue(Path parquet, String query) throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:duckdb:"); Statement s = c.createStatement()) {
            s.execute("CREATE VIEW p AS SELECT * FROM read_parquet('" + parquet.toString().replace('\\', '/') + "')");
            try (ResultSet rs = s.executeQuery(query)) {
                rs.next();
                return rs.getString(1);
            }
        }
    }

    // ---------- Word, Markdown and text ----------

    private Path docx(String name, String[][]... tables) throws Exception {
        Path file = workDir.resolve(name);
        try (org.apache.poi.xwpf.usermodel.XWPFDocument document = new org.apache.poi.xwpf.usermodel.XWPFDocument();
             OutputStream out = Files.newOutputStream(file)) {
            document.createParagraph().createRun().setText("Quarterly report. The numbers are in the table below.");
            for (String[][] rows : tables) {
                org.apache.poi.xwpf.usermodel.XWPFTable table = document.createTable(rows.length, rows[0].length);
                for (int r = 0; r < rows.length; r++) {
                    for (int c = 0; c < rows[r].length; c++) {
                        table.getRow(r).getCell(c).setText(rows[r][c]);
                    }
                }
                document.createParagraph();
            }
            document.write(out);
        }
        return file;
    }

    @Test
    void wordTablesAreReadWithTypesAndTheTableCanBeChosen() throws Exception {
        Path file = docx("upload.docx",
                new String[][]{{"Contents", "Page"}, {"Summary", "1"}},
                new String[][]{{"region", "revenue", "day"}, {"North", "1200.50", "2026-01-05"}, {"South", "800", "2026-01-06"}});

        ParquetConverter.Result first = converter.convert(file, FileFormat.DOCX, null, workDir, workDir.resolve("a.parquet"));
        assertThat(types(first)).containsKeys("Contents", "Page");

        ParquetConverter.Result second = converter.convert(file, FileFormat.DOCX, "2", workDir, workDir.resolve("b.parquet"));
        assertThat(second.rowCount()).isEqualTo(2);
        assertThat(types(second)).containsExactly(
                Map.entry("region", ColumnType.TEXT),
                Map.entry("revenue", ColumnType.DECIMAL),
                Map.entry("day", ColumnType.DATE));
    }

    @Test
    void documentsWithoutTablesOrWithAWrongTableNumberExplainWhatToDo() throws Exception {
        Path noTables = workDir.resolve("notes.docx");
        try (org.apache.poi.xwpf.usermodel.XWPFDocument document = new org.apache.poi.xwpf.usermodel.XWPFDocument();
             OutputStream out = Files.newOutputStream(noTables)) {
            document.createParagraph().createRun().setText("Just text.");
            document.write(out);
        }
        assertThatThrownBy(() -> converter.convert(noTables, FileFormat.DOCX, null, workDir, workDir.resolve("x.parquet")))
                .hasMessageContaining("has no tables");

        Path one = docx("one.docx", new String[][]{{"a", "b"}, {"1", "2"}});
        assertThatThrownBy(() -> converter.convert(one, FileFormat.DOCX, "3", workDir, workDir.resolve("y.parquet")))
                .hasMessage("There is no table 3. The document has 1 table.");
    }

    @Test
    void markdownTablesAreRead() throws Exception {
        Path md = write("upload.md", """
                # Sales

                Example of the format (not data):

                ```
                | x | y |
                |---|---|
                | 1 | 2 |
                ```

                | Region | Revenue | Note |
                |:-------|--------:|------|
                | North  | **1200.5** | a \\| b |
                | South  | 800     |
                | East   | 950     | ok |

                More text after the table.
                """);

        ParquetConverter.Result result = converter.convert(md, FileFormat.MARKDOWN, null, workDir, workDir.resolve("m.parquet"));

        assertThat(result.rowCount()).isEqualTo(3);
        assertThat(types(result)).containsExactly(
                Map.entry("Region", ColumnType.TEXT),
                Map.entry("Revenue", ColumnType.DECIMAL),
                Map.entry("Note", ColumnType.TEXT));
        assertThat(parquetValue(workDir.resolve("m.parquet"), "SELECT Note FROM p WHERE Region = 'North'")).isEqualTo("a | b");
    }

    @Test
    void tabSeparatedTextIsDetected() throws Exception {
        Path txt = write("upload.txt", "city\tpopulation\nDelhi\t32941000\nMumbai\t21673000\n");

        ParquetConverter.Result result = converter.convert(txt, FileFormat.TEXT, null, workDir, workDir.resolve("t.parquet"));

        assertThat(types(result)).containsExactly(Map.entry("city", ColumnType.TEXT), Map.entry("population", ColumnType.INTEGER));
    }
}
