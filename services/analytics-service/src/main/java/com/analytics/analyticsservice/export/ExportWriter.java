package com.analytics.analyticsservice.export;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CreationHelper;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Writes rows to a CSV or Excel file. Text that a spreadsheet would run as a formula (starting with
 * =, +, -, @, tab or carriage return) is written with a leading apostrophe in CSV, so opening a
 * download can never run anything; Excel cells are always plain values, never formulas.
 */
public abstract class ExportWriter implements AutoCloseable {

    public abstract void header(List<String> names) throws IOException;

    public abstract void row(Object[] values) throws IOException;

    @Override
    public abstract void close() throws IOException;

    public static ExportWriter open(ExportFormat format, Path file, String sheetName) throws IOException {
        return format == ExportFormat.CSV ? new Csv(file) : new Xlsx(file, sheetName);
    }

    // ---------- CSV ----------

    static final class Csv extends ExportWriter {

        private final BufferedWriter out;

        Csv(Path file) throws IOException {
            OutputStream stream = Files.newOutputStream(file);
            stream.write(new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF}); // BOM: Excel then reads UTF-8 correctly
            this.out = new BufferedWriter(new OutputStreamWriter(stream, StandardCharsets.UTF_8), 64 * 1024);
        }

        @Override
        public void header(List<String> names) throws IOException {
            line(names.toArray());
        }

        @Override
        public void row(Object[] values) throws IOException {
            line(values);
        }

        private void line(Object[] values) throws IOException {
            for (int i = 0; i < values.length; i++) {
                if (i > 0) {
                    out.write(',');
                }
                out.write(cell(values[i]));
            }
            out.write("\r\n");
        }

        static String cell(Object value) {
            if (value == null) {
                return "";
            }
            if (value instanceof Number || value instanceof Boolean) {
                return value instanceof BigDecimal d ? d.toPlainString() : value.toString();
            }
            String text = value instanceof LocalDateTime t ? t.toString().replace('T', ' ') : value.toString();
            if (!text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0) {
                text = "'" + text;
            }
            if (text.indexOf(',') >= 0 || text.indexOf('"') >= 0 || text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0) {
                return '"' + text.replace("\"", "\"\"") + '"';
            }
            return text;
        }

        @Override
        public void close() throws IOException {
            out.close();
        }
    }

    // ---------- Excel ----------

    static final class Xlsx extends ExportWriter {

        private static final int MAX_TEXT = 32_767; // Excel's limit for one cell

        private final Path file;
        private final SXSSFWorkbook workbook = new SXSSFWorkbook(200);
        private final SXSSFSheet sheet;
        private final CellStyle headerStyle;
        private final CellStyle dateStyle;
        private final CellStyle dateTimeStyle;
        private int rowIndex;
        private int width;

        Xlsx(Path file, String sheetName) {
            this.file = file;
            workbook.setCompressTempFiles(true);
            this.sheet = workbook.createSheet(safeSheetName(sheetName));
            CreationHelper helper = workbook.getCreationHelper();
            Font bold = workbook.createFont();
            bold.setBold(true);
            headerStyle = workbook.createCellStyle();
            headerStyle.setFont(bold);
            dateStyle = workbook.createCellStyle();
            dateStyle.setDataFormat(helper.createDataFormat().getFormat("yyyy-mm-dd"));
            dateTimeStyle = workbook.createCellStyle();
            dateTimeStyle.setDataFormat(helper.createDataFormat().getFormat("yyyy-mm-dd hh:mm:ss"));
        }

        @Override
        public void header(List<String> names) {
            width = names.size();
            Row row = sheet.createRow(rowIndex++);
            for (int i = 0; i < names.size(); i++) {
                Cell cell = row.createCell(i);
                cell.setCellValue(names.get(i));
                cell.setCellStyle(headerStyle);
                sheet.setColumnWidth(i, Math.min(60, Math.max(12, names.get(i).length() + 4)) * 256);
            }
            sheet.createFreezePane(0, 1);
        }

        @Override
        public void row(Object[] values) {
            Row row = sheet.createRow(rowIndex++);
            for (int i = 0; i < values.length; i++) {
                Object value = values[i];
                if (value == null) {
                    continue;
                }
                Cell cell = row.createCell(i);
                switch (value) {
                    case Number n -> cell.setCellValue(n.doubleValue());
                    case Boolean b -> cell.setCellValue(b);
                    case LocalDate d -> {
                        cell.setCellValue(d);
                        cell.setCellStyle(dateStyle);
                    }
                    case LocalDateTime t -> {
                        cell.setCellValue(t);
                        cell.setCellStyle(dateTimeStyle);
                    }
                    default -> {
                        String text = value.toString();
                        cell.setCellValue(text.length() > MAX_TEXT ? text.substring(0, MAX_TEXT) : text);
                    }
                }
            }
        }

        @Override
        public void close() throws IOException {
            if (width > 0 && rowIndex > 1) {
                sheet.setAutoFilter(new org.apache.poi.ss.util.CellRangeAddress(0, rowIndex - 1, 0, width - 1));
            }
            try (OutputStream out = Files.newOutputStream(file)) {
                workbook.write(out);
            } finally {
                workbook.close(); // also removes the temporary files
            }
        }

        /** Excel sheet names: at most 31 characters, none of \ / ? * [ ] : */
        static String safeSheetName(String name) {
            String clean = name == null ? "" : name.replaceAll("[\\\\/?*\\[\\]:]", " ").strip();
            if (clean.isEmpty()) {
                clean = "Data";
            }
            if (clean.startsWith("'")) {
                clean = clean.substring(1);
            }
            return clean.length() > 31 ? clean.substring(0, 31) : clean;
        }
    }
}
