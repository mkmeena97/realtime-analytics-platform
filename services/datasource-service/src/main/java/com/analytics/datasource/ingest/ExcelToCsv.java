package com.analytics.datasource.ingest;

import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.BufferedWriter;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Writes one Excel sheet as a plain CSV, so it goes through the same type detection as CSV uploads.
 * The first non-empty row is the header. Numbers, dates, booleans and cached formula results are
 * written in a neutral format (ISO dates, plain decimals) so their types can be detected.
 */
final class ExcelToCsv {

    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private ExcelToCsv() {
    }

    static void convert(Path input, Path output, String sheetName, long maxRows, int maxColumns) throws IOException {
        try (Workbook workbook = WorkbookFactory.create(input.toFile(), null, true)) {
            Sheet sheet = pickSheet(workbook, sheetName);
            try (BufferedWriter out = Files.newBufferedWriter(output, StandardCharsets.UTF_8)) {
                int width = -1;
                long rows = 0;
                for (Row row : sheet) {
                    List<String> values = rowValues(row, width < 0 ? row.getLastCellNum() : width);
                    if (values.stream().allMatch(String::isEmpty)) {
                        continue; // skip blank rows, including those before the header
                    }
                    if (width < 0) {
                        width = values.size();
                        if (width > maxColumns) {
                            throw new IngestionException("The sheet has more than " + maxColumns + " columns.");
                        }
                    } else if (++rows > maxRows) {
                        throw new IngestionException("The sheet has more than " + maxRows + " rows.");
                    }
                    writeCsvLine(out, values);
                }
                if (width < 0 || rows == 0) {
                    throw new IngestionException("Sheet \"" + sheet.getSheetName() + "\" has no data rows. "
                            + "Sheets in this file: " + String.join(", ", sheetNames(workbook))
                            + ". Type the sheet name in the Sheet box and upload again.");
                }
            }
        } catch (EncryptedDocumentException e) {
            throw new IngestionException("Password-protected Excel files are not supported.", e);
        } catch (IngestionException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new IngestionException("The Excel file could not be read. Check that it opens in Excel.", e);
        }
    }

    private static Sheet pickSheet(Workbook workbook, String sheetName) {
        if (workbook.getNumberOfSheets() == 0) {
            throw new IngestionException("The Excel file has no sheets.");
        }
        if (sheetName == null || sheetName.isBlank()) {
            return workbook.getSheetAt(0);
        }
        Sheet sheet = workbook.getSheet(sheetName.strip());
        if (sheet == null) {
            throw new IngestionException("There is no sheet named \"" + sheetName.strip() + "\". Sheets in this file: "
                    + String.join(", ", sheetNames(workbook)) + ".");
        }
        return sheet;
    }

    private static List<String> sheetNames(Workbook workbook) {
        List<String> names = new ArrayList<>();
        workbook.forEach(s -> names.add(s.getSheetName()));
        return names;
    }

    private static List<String> rowValues(Row row, int width) {
        List<String> values = new ArrayList<>(Math.max(width, 0));
        for (int i = 0; i < width; i++) {
            Cell cell = row.getCell(i, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
            values.add(cell == null ? "" : cellText(cell, cell.getCellType()));
        }
        return values;
    }

    private static String cellText(Cell cell, CellType type) {
        return switch (type) {
            case STRING -> cell.getStringCellValue().strip();
            case BOOLEAN -> Boolean.toString(cell.getBooleanCellValue());
            case NUMERIC -> DateUtil.isCellDateFormatted(cell) ? dateText(cell.getLocalDateTimeCellValue()) : numberText(cell.getNumericCellValue());
            case FORMULA -> cellText(cell, cell.getCachedFormulaResultType());
            default -> ""; // BLANK, ERROR
        };
    }

    private static String dateText(LocalDateTime value) {
        if (value == null) {
            return "";
        }
        return value.toLocalTime().toSecondOfDay() == 0 ? value.toLocalDate().toString() : value.format(TIMESTAMP);
    }

    private static String numberText(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return "";
        }
        if (value == Math.rint(value) && Math.abs(value) < 1e15) {
            return Long.toString((long) value);
        }
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    /** RFC 4180: quote only when needed, double any quotes. */
    private static void writeCsvLine(BufferedWriter out, List<String> values) throws IOException {
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                out.write(',');
            }
            String v = values.get(i);
            if (v.indexOf(',') >= 0 || v.indexOf('"') >= 0 || v.indexOf('\n') >= 0 || v.indexOf('\r') >= 0) {
                out.write('"');
                out.write(v.replace("\"", "\"\""));
                out.write('"');
            } else {
                out.write(v);
            }
        }
        out.newLine();
    }
}
