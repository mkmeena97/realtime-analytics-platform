package com.analytics.datasource.ingest;

import com.analytics.datasource.source.DataSource.FileFormat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;

/**
 * Decides the file format from the extension AND the file's actual bytes, so a renamed
 * executable or a spreadsheet saved with the wrong extension is rejected up front.
 */
public final class UploadInspector {

    private static final byte[] ZIP_MAGIC = {0x50, 0x4B, 0x03, 0x04};
    private static final byte[] OLE2_MAGIC = {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1};
    private static final int SNIFF_BYTES = 8192;

    private UploadInspector() {
    }

    public static FileFormat formatFromName(String filename) {
        String ext = extension(filename);
        return switch (ext) {
            case "csv" -> FileFormat.CSV;
            case "txt", "tsv", "tab" -> FileFormat.TEXT;
            case "xlsx", "xls" -> FileFormat.EXCEL;
            case "json", "ndjson", "jsonl" -> FileFormat.JSON;
            case "docx" -> FileFormat.DOCX;
            case "md", "markdown" -> FileFormat.MARKDOWN;
            case "doc" -> throw new IngestionException("Old Word files (.doc) are not supported. Save the document as .docx and upload again.");
            default -> throw new IngestionException("Unsupported file type. Upload a CSV, Excel (.xlsx, .xls), JSON, "
                    + "Word (.docx), Markdown (.md) or text (.txt) file.");
        };
    }

    /** Checks that the content really is what the extension says. */
    public static void verifyContent(Path file, String filename) throws IOException {
        byte[] head;
        try (InputStream in = Files.newInputStream(file)) {
            head = in.readNBytes(SNIFF_BYTES);
        }
        if (head.length == 0) {
            throw new IngestionException("The file is empty.");
        }
        String ext = extension(filename);
        boolean ok = switch (ext) {
            case "xlsx", "docx" -> startsWith(head, ZIP_MAGIC);
            case "xls" -> startsWith(head, OLE2_MAGIC) || startsWith(head, ZIP_MAGIC);
            case "json", "ndjson", "jsonl" -> isText(head) && startsWithJson(head);
            default -> isText(head);
        };
        if (!ok) {
            throw new IngestionException("The file content does not match its ." + ext + " extension.");
        }
    }

    /** Keeps only the last path segment and printable characters, limited to 255 characters. */
    public static String cleanFilename(String filename) {
        if (filename == null) {
            return "upload";
        }
        String name = filename.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        name = name.replaceAll("[\\p{Cntrl}\"]", "").strip();
        if (name.isEmpty()) {
            return "upload";
        }
        return name.length() > 255 ? name.substring(name.length() - 255) : name;
    }

    public static String extension(String filename) {
        String name = cleanFilename(filename);
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    public static String baseName(String filename) {
        String name = cleanFilename(filename);
        int dot = name.lastIndexOf('.');
        return dot <= 0 ? name : name.substring(0, dot);
    }

    private static boolean startsWith(byte[] data, byte[] prefix) {
        return data.length >= prefix.length && Arrays.equals(data, 0, prefix.length, prefix, 0, prefix.length);
    }

    /** Text files have no NUL bytes (UTF-8 text never contains them). */
    private static boolean isText(byte[] data) {
        for (byte b : data) {
            if (b == 0) {
                return false;
            }
        }
        return true;
    }

    private static boolean startsWithJson(byte[] data) {
        int i = 0;
        if (data.length >= 3 && (data[0] & 0xFF) == 0xEF && (data[1] & 0xFF) == 0xBB && (data[2] & 0xFF) == 0xBF) {
            i = 3; // UTF-8 byte order mark
        }
        while (i < data.length && Character.isWhitespace(data[i])) {
            i++;
        }
        return i < data.length && (data[i] == '[' || data[i] == '{');
    }
}
