package com.analytics.datasource.ingest;

import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTcPr;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Reads the tables in a Word (.docx) or Markdown document. The data of a document is its tables:
 * each table's first row is the header, the other rows are the data. The chosen table is written
 * as CSV, so it goes through the same type detection as a CSV upload.
 */
final class DocumentTables {

    /** A GitHub-style table delimiter row, e.g. "| --- | :---: |". */
    private static final Pattern DELIMITER_ROW = Pattern.compile("^\\s*\\|?\\s*:?-{3,}:?\\s*(\\|\\s*:?-{3,}:?\\s*)*\\|?\\s*$");

    private DocumentTables() {
    }

    // ---------- Word ----------

    static List<List<List<String>>> fromDocx(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file); XWPFDocument document = new XWPFDocument(in)) {
            List<List<List<String>>> tables = new ArrayList<>();
            for (XWPFTable table : document.getTables()) {
                List<List<String>> rows = new ArrayList<>();
                for (XWPFTableRow row : table.getRows()) {
                    List<String> cells = new ArrayList<>();
                    for (XWPFTableCell cell : row.getTableCells()) {
                        cells.add(cellText(cell));
                        // A cell merged across columns keeps the other columns in place.
                        for (int i = 1; i < gridSpan(cell); i++) {
                            cells.add("");
                        }
                    }
                    rows.add(cells);
                }
                tables.add(rows);
            }
            return tables;
        } catch (EncryptedDocumentException e) {
            throw new IngestionException("Password-protected Word files are not supported.", e);
        } catch (IngestionException e) {
            throw e;
        } catch (RuntimeException | IOException e) {
            throw new IngestionException("The Word file could not be read. Check that it opens in Word and is a .docx file.", e);
        }
    }

    private static String cellText(XWPFTableCell cell) {
        return cell.getParagraphs().stream()
                .map(XWPFParagraph::getText)
                .map(String::strip)
                .filter(t -> !t.isEmpty())
                .collect(Collectors.joining(" "));
    }

    private static int gridSpan(XWPFTableCell cell) {
        CTTcPr properties = cell.getCTTc().getTcPr();
        if (properties == null || properties.getGridSpan() == null || properties.getGridSpan().getVal() == null) {
            return 1;
        }
        return Math.max(1, Math.min(properties.getGridSpan().getVal().intValue(), 1000));
    }

    // ---------- Markdown ----------

    static List<List<List<String>>> fromMarkdown(Path file) throws IOException {
        List<String> lines = readUtf8Lines(file);
        List<List<List<String>>> tables = new ArrayList<>();
        boolean inCode = false;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String trimmed = line.strip();
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                inCode = !inCode; // tables inside code blocks are examples, not data
                continue;
            }
            if (inCode || i + 1 >= lines.size() || !line.contains("|") || !DELIMITER_ROW.matcher(lines.get(i + 1)).matches()) {
                continue;
            }
            List<String> header = splitRow(line);
            List<List<String>> rows = new ArrayList<>();
            rows.add(header);
            int j = i + 2;
            for (; j < lines.size(); j++) {
                String row = lines.get(j);
                if (row.isBlank() || !row.contains("|")) {
                    break;
                }
                rows.add(fitTo(splitRow(row), header.size()));
            }
            tables.add(rows);
            i = j - 1;
        }
        return tables;
    }

    /** Splits "| a | b \\| c |" into ["a", "b | c"]: unescaped pipes separate cells. */
    static List<String> splitRow(String line) {
        String text = line.strip();
        if (text.startsWith("|")) {
            text = text.substring(1);
        }
        if (text.endsWith("|") && !text.endsWith("\\|")) {
            text = text.substring(0, text.length() - 1);
        }
        List<String> cells = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < text.length() && text.charAt(i + 1) == '|') {
                current.append('|');
                i++;
            } else if (c == '|') {
                cells.add(clean(current.toString()));
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        cells.add(clean(current.toString()));
        return cells;
    }

    /** Removes simple emphasis and code marks around a whole cell ("**42**", "`id`"). */
    private static String clean(String cell) {
        String text = cell.strip();
        for (String mark : new String[]{"**", "__", "`", "*", "_"}) {
            if (text.length() > 2 * mark.length() && text.startsWith(mark) && text.endsWith(mark)) {
                text = text.substring(mark.length(), text.length() - mark.length()).strip();
            }
        }
        return text;
    }

    private static List<String> fitTo(List<String> cells, int width) {
        List<String> fitted = new ArrayList<>(cells.subList(0, Math.min(cells.size(), width)));
        while (fitted.size() < width) {
            fitted.add("");
        }
        return fitted;
    }

    private static List<String> readUtf8Lines(Path file) throws IOException {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(Files.readAllBytes(file)))
                    .toString()
                    .replace("﻿", "")
                    .lines()
                    .toList();
        } catch (CharacterCodingException e) {
            throw new IngestionException("The file is not UTF-8 text. Save it as UTF-8 and upload again.", e);
        }
    }

    // ---------- Choosing a table and writing it ----------

    /**
     * Writes one table as CSV.
     *
     * @param tableNumber 1-based table number as typed by the user, or null/blank for the first table
     *                    that has data
     */
    static void writeTable(List<List<List<String>>> tables, String tableNumber, Path output, long maxRows,
                           int maxColumns, String kind) throws IOException {
        if (tables.isEmpty()) {
            throw new IngestionException("The " + kind + " has no tables. Only tables are read as data: put the data "
                    + "in a table, with column names in the first row, and upload again.");
        }
        List<List<String>> table = pick(tables, tableNumber, kind);
        List<String> header = table.get(0);
        if (header.size() > maxColumns) {
            throw new IngestionException("The table has more than " + maxColumns + " columns.");
        }
        if (table.size() - 1 > maxRows) {
            throw new IngestionException("The table has more than " + maxRows + " rows.");
        }
        try (BufferedWriter out = Files.newBufferedWriter(output, StandardCharsets.UTF_8)) {
            for (List<String> row : table) {
                CsvWriter.writeLine(out, fitTo(row, header.size()));
            }
        }
    }

    private static List<List<String>> pick(List<List<List<String>>> tables, String tableNumber, String kind) {
        String count = tables.size() == 1 ? "1 table" : tables.size() + " tables";
        if (tableNumber == null || tableNumber.isBlank()) {
            return tables.stream().filter(DocumentTables::hasData).findFirst()
                    .orElseThrow(() -> new IngestionException("The tables in this " + kind
                            + " have no data rows below their header row."));
        }
        int number;
        try {
            number = Integer.parseInt(tableNumber.strip());
        } catch (NumberFormatException e) {
            throw new IngestionException("The table number must be a whole number, e.g. 2.");
        }
        if (number < 1 || number > tables.size()) {
            throw new IngestionException("There is no table " + number + ". The " + kind + " has " + count + ".");
        }
        List<List<String>> table = tables.get(number - 1);
        if (!hasData(table)) {
            throw new IngestionException("Table " + number + " has no data rows below its header row. The " + kind
                    + " has " + count + ".");
        }
        return table;
    }

    private static boolean hasData(List<List<String>> table) {
        return table.size() >= 2 && table.get(0).stream().anyMatch(c -> !c.isBlank())
                && table.subList(1, table.size()).stream().anyMatch(row -> row.stream().anyMatch(c -> !c.isBlank()));
    }
}
