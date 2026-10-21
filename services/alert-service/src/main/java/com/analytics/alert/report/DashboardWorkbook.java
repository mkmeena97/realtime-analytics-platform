package com.analytics.alert.report;

import com.analytics.alert.report.ReportContent.Loaded;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import tools.jackson.databind.JsonNode;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A dashboard as an Excel file: a Summary sheet with the number cards and a list of the charts,
 * then one sheet per chart with the data behind it. Values are plain values, never formulas.
 */
public final class DashboardWorkbook {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", Locale.ENGLISH);

    private DashboardWorkbook() {
    }

    public static byte[] render(String dashboardName, List<Loaded> charts, Instant at, ZoneId zone) {
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Font boldFont = workbook.createFont();
            boldFont.setBold(true);
            CellStyle bold = workbook.createCellStyle();
            bold.setFont(boldFont);
            Font titleFont = workbook.createFont();
            titleFont.setBold(true);
            titleFont.setFontHeightInPoints((short) 14);
            CellStyle title = workbook.createCellStyle();
            title.setFont(titleFont);

            Set<String> names = new HashSet<>();
            Sheet summary = workbook.createSheet(unique("Summary", names));
            int r = 0;
            cell(summary.createRow(r++), 0, dashboardName, title);
            cell(summary.createRow(r++), 0, "Exported " + WHEN.format(at.atZone(zone)) + " (" + zone.getId() + ")", null);
            r++;
            Row head = summary.createRow(r++);
            cell(head, 0, "Chart", bold);
            cell(head, 1, "Value", bold);
            cell(head, 2, "Where to find the data", bold);

            for (Loaded chart : charts) {
                Row row = summary.createRow(r++);
                cell(row, 0, chart.title(), null);
                if (!chart.ok()) {
                    cell(row, 2, chart.reason(), null);
                    continue;
                }
                if (chart.type().equals("KPI")) {
                    JsonNode value = chart.result().path("rows").path(0).path(0);
                    if (value.isNumber()) {
                        row.createCell(1).setCellValue(value.asDouble());
                    }
                    continue;
                }
                String sheetName = unique(chart.title(), names);
                cell(row, 2, "Sheet \"" + sheetName + "\"", null);
                data(workbook.createSheet(sheetName), chart.result(), bold);
            }
            summary.setColumnWidth(0, 40 * 256);
            summary.setColumnWidth(1, 18 * 256);
            summary.setColumnWidth(2, 50 * 256);

            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            workbook.write(bytes);
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The chart's rows: group label, series (when split), then each value. */
    private static void data(Sheet sheet, JsonNode result, CellStyle bold) {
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
        Row head = sheet.createRow(0);
        for (int c = 0; c < header.size(); c++) {
            cell(head, c, header.get(c), bold);
            sheet.setColumnWidth(c, Math.min(50, Math.max(14, header.get(c).length() + 4)) * 256);
        }
        int r = 1;
        for (JsonNode values : result.path("rows")) {
            Row row = sheet.createRow(r++);
            for (int c = 0; c < values.size(); c++) {
                JsonNode value = values.get(c);
                boolean label = (grouped && c == 0) || (split && c == 1);
                if (label) {
                    cell(row, c, ReportFormat.label(value, split && c == 1 ? result.path("breakdown") : dimension), null);
                } else if (value.isNumber()) {
                    row.createCell(c).setCellValue(value.asDouble());
                } else if (!value.isNull()) {
                    cell(row, c, value.asString(), null);
                }
            }
        }
        sheet.createFreezePane(0, 1);
    }

    private static void cell(Row row, int column, String text, CellStyle style) {
        Cell cell = row.createCell(column);
        cell.setCellValue(text == null ? "" : text);
        if (style != null) {
            cell.setCellStyle(style);
        }
    }

    /** A sheet name Excel accepts (31 characters, none of \ / ? * [ ] :), not used yet in this file. */
    static String unique(String name, Set<String> used) {
        String base = name == null ? "" : name.replaceAll("[\\\\/?*\\[\\]:']", " ").replaceAll("\\s+", " ").strip();
        if (base.isEmpty()) {
            base = "Chart";
        }
        if (base.length() > 31) {
            base = base.substring(0, 31).strip();
        }
        String candidate = base;
        for (int n = 2; used.contains(candidate.toLowerCase(Locale.ROOT)); n++) {
            String suffix = " (" + n + ")";
            candidate = (base.length() + suffix.length() > 31 ? base.substring(0, 31 - suffix.length()).strip() : base) + suffix;
        }
        used.add(candidate.toLowerCase(Locale.ROOT));
        return candidate;
    }
}
