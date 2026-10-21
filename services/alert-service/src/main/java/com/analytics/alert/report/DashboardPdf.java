package com.analytics.alert.report;

import com.analytics.alert.report.ReportContent.Block;
import com.analytics.alert.report.ReportContent.Image;
import com.analytics.alert.report.ReportContent.Kpi;
import com.analytics.alert.report.ReportContent.Missing;
import com.analytics.alert.report.ReportContent.Report;
import com.analytics.alert.report.ReportContent.TableBlock;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Locale;

/**
 * A dashboard as an A4 PDF: the name and date, number cards in rows of three, every chart as a
 * picture, tables as tables, and page numbers. Text uses a system font that covers more than
 * Western European characters when one is installed (DejaVu Sans in Docker, Arial or Segoe UI on
 * Windows), embedded so the file looks the same everywhere.
 */
public final class DashboardPdf {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", Locale.ENGLISH);
    private static final float MARGIN = 40;
    private static final float WIDTH = PDRectangle.A4.getWidth() - 2 * MARGIN;
    private static final float BOTTOM = MARGIN + 24; // room for the page number
    private static final Color INK = new Color(0x172231);
    private static final Color MUTED = new Color(0x5B6778);
    private static final Color LINE = new Color(0xDCE1E8);
    private static final int KPIS_PER_ROW = 3;
    private static final float GAP = 8;

    private static final String[][] FONT_FILES = {
            {"/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"},
            {"/usr/share/fonts/dejavu/DejaVuSans.ttf", "/usr/share/fonts/dejavu/DejaVuSans-Bold.ttf"},
            {"C:/Windows/Fonts/segoeui.ttf", "C:/Windows/Fonts/segoeuib.ttf"},
            {"C:/Windows/Fonts/arial.ttf", "C:/Windows/Fonts/arialbd.ttf"},
            {"/System/Library/Fonts/Supplemental/Arial.ttf", "/System/Library/Fonts/Supplemental/Arial Bold.ttf"},
    };

    private final PDDocument doc;
    private final PDFont regular;
    private final PDFont bold;
    private final boolean standardFonts;
    private PDPageContentStream out;
    private float y;

    private DashboardPdf(PDDocument doc) throws IOException {
        this.doc = doc;
        PDFont[] fonts = loadFonts(doc);
        this.standardFonts = fonts == null;
        this.regular = fonts == null ? new PDType1Font(Standard14Fonts.FontName.HELVETICA) : fonts[0];
        this.bold = fonts == null ? new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD) : fonts[1];
    }

    private static PDFont[] loadFonts(PDDocument doc) {
        for (String[] pair : FONT_FILES) {
            File plain = new File(pair[0]);
            File heavy = new File(pair[1]);
            if (plain.isFile() && heavy.isFile()) {
                try {
                    return new PDFont[]{PDType0Font.load(doc, plain), PDType0Font.load(doc, heavy)};
                } catch (IOException | RuntimeException ignored) {
                    // try the next one
                }
            }
        }
        return null;
    }

    /** The PDF file's bytes. */
    public static byte[] render(Report report, Instant at, ZoneId zone) {
        try (PDDocument doc = new PDDocument()) {
            new DashboardPdf(doc).write(report, at, zone);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            doc.save(bytes);
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void write(Report report, Instant at, ZoneId zone) throws IOException {
        PDDocumentInformation info = doc.getDocumentInformation();
        info.setTitle(report.dashboardName());
        info.setCreator("Analytics");
        Calendar created = GregorianCalendar.from(at.atZone(zone));
        info.setCreationDate(created);

        newPage();
        text(report.dashboardName(), bold, 20, INK, MARGIN, y - 20, WIDTH);
        y -= 34;
        text("Exported " + WHEN.format(at.atZone(zone)) + " (" + zone.getId() + ")", regular, 10, MUTED, MARGIN, y - 10, WIDTH);
        y -= 22;

        List<Kpi> kpis = new ArrayList<>();
        for (Block block : report.blocks()) {
            if (block instanceof Kpi kpi) {
                kpis.add(kpi);
                continue;
            }
            flushKpis(kpis);
            switch (block) {
                case Image image -> image(image);
                case TableBlock table -> table(table);
                case Missing missing -> missing(missing);
                case Kpi ignored -> { /* handled above */ }
            }
        }
        flushKpis(kpis);
        if (report.blocks().isEmpty()) {
            text("This dashboard has no charts yet.", regular, 11, MUTED, MARGIN, y - 24, WIDTH);
        }
        out.close();
        pageNumbers(report.dashboardName());
    }

    // ---------- Blocks ----------

    private void flushKpis(List<Kpi> kpis) throws IOException {
        float cardWidth = (WIDTH - GAP * (KPIS_PER_ROW - 1)) / KPIS_PER_ROW;
        float cardHeight = 58;
        for (int start = 0; start < kpis.size(); start += KPIS_PER_ROW) {
            room(cardHeight + 12);
            y -= 12;
            for (int i = start; i < Math.min(kpis.size(), start + KPIS_PER_ROW); i++) {
                Kpi kpi = kpis.get(i);
                float x = MARGIN + (i - start) * (cardWidth + GAP);
                box(x, y - cardHeight, cardWidth, cardHeight);
                text(kpi.title(), regular, 9, MUTED, x + 10, y - 18, cardWidth - 20);
                text(kpi.value(), bold, 18, INK, x + 10, y - 44, cardWidth - 20);
            }
            y -= cardHeight;
        }
        kpis.clear();
    }

    private void image(Image image) throws IOException {
        float height = WIDTH * ChartImages.HEIGHT / ChartImages.WIDTH;
        room(28 + height);
        title(image.title());
        PDImageXObject picture = PDImageXObject.createFromByteArray(doc, image.png(), image.contentId());
        out.drawImage(picture, MARGIN, y - height, WIDTH, height);
        y -= height;
    }

    private void table(TableBlock table) throws IOException {
        float rowHeight = 18;
        room(28 + rowHeight * 2);
        title(table.title());
        int columns = Math.max(1, table.header().size());
        float columnWidth = WIDTH / columns;
        row(table.header(), bold, columnWidth, rowHeight);
        for (List<String> cells : table.rows()) {
            if (y - rowHeight < BOTTOM) {
                newPage();
                row(table.header(), bold, columnWidth, rowHeight);
            }
            row(cells, regular, columnWidth, rowHeight);
        }
        if (table.truncated()) {
            room(16);
            text("Showing the first " + table.rows().size() + " rows.", regular, 8, MUTED, MARGIN, y - 12, WIDTH);
            y -= 16;
        }
    }

    private void row(List<String> cells, PDFont font, float columnWidth, float height) throws IOException {
        for (int c = 0; c < cells.size(); c++) {
            String cell = fit(cells.get(c), font, 9, columnWidth - 8);
            float x = MARGIN + c * columnWidth + 4;
            if (c > 0) {
                x = MARGIN + (c + 1) * columnWidth - 4 - width(cell, font, 9);
            }
            text(cell, font, 9, font == bold ? MUTED : INK, x, y - 12, columnWidth);
        }
        y -= height;
        out.setStrokingColor(LINE);
        out.setLineWidth(0.5f);
        out.moveTo(MARGIN, y + 2);
        out.lineTo(MARGIN + WIDTH, y + 2);
        out.stroke();
    }

    private void missing(Missing missing) throws IOException {
        List<String> lines = wrap(missing.reason(), regular, 10, WIDTH);
        room(28 + lines.size() * 14);
        title(missing.title());
        for (String line : lines) {
            text(line, regular, 10, MUTED, MARGIN, y - 11, WIDTH);
            y -= 14;
        }
    }

    private void title(String title) throws IOException {
        y -= 14;
        text(title, bold, 12, INK, MARGIN, y - 12, WIDTH);
        y -= 20;
    }

    // ---------- Page handling ----------

    private void newPage() throws IOException {
        if (out != null) {
            out.close();
        }
        PDPage page = new PDPage(PDRectangle.A4);
        doc.addPage(page);
        out = new PDPageContentStream(doc, page);
        y = PDRectangle.A4.getHeight() - MARGIN;
    }

    /** Starts a new page when {@code needed} points do not fit on this one. */
    private void room(float needed) throws IOException {
        if (y - needed < BOTTOM) {
            newPage();
        }
    }

    private void pageNumbers(String name) throws IOException {
        int pages = doc.getNumberOfPages();
        for (int i = 0; i < pages; i++) {
            try (PDPageContentStream footer = new PDPageContentStream(doc, doc.getPage(i),
                    PDPageContentStream.AppendMode.APPEND, true, true)) {
                String label = fit(name, regular, 8, WIDTH - 80) + "  ·  Page " + (i + 1) + " of " + pages;
                writeText(footer, label, regular, 8, MUTED, MARGIN, MARGIN - 4);
            }
        }
    }

    // ---------- Text ----------

    private void text(String text, PDFont font, float size, Color colour, float x, float baseline, float maxWidth) throws IOException {
        writeText(out, fit(text, font, size, maxWidth), font, size, colour, x, baseline);
    }

    private void writeText(PDPageContentStream stream, String text, PDFont font, float size, Color colour, float x, float baseline)
            throws IOException {
        stream.beginText();
        stream.setFont(font, size);
        stream.setNonStrokingColor(colour);
        stream.newLineAtOffset(x, baseline);
        stream.showText(printable(text, font));
        stream.endText();
    }

    private void box(float x, float y0, float w, float h) throws IOException {
        out.setStrokingColor(LINE);
        out.setLineWidth(0.8f);
        out.addRect(x, y0, w, h);
        out.stroke();
    }

    /** Shortens text with "…" until it fits. */
    String fit(String text, PDFont font, float size, float maxWidth) throws IOException {
        String value = text == null ? "" : text.replaceAll("\\s+", " ").strip();
        if (width(value, font, size) <= maxWidth) {
            return value;
        }
        String ellipsis = standardFonts ? "..." : "…";
        while (!value.isEmpty() && width(value + ellipsis, font, size) > maxWidth) {
            value = value.substring(0, value.length() - 1);
        }
        return value.strip() + ellipsis;
    }

    private List<String> wrap(String text, PDFont font, float size, float maxWidth) throws IOException {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : (text == null ? "" : text).split("\\s+")) {
            String next = line.isEmpty() ? word : line + " " + word;
            if (width(next, font, size) > maxWidth && !line.isEmpty()) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(next);
            }
        }
        if (!line.isEmpty()) {
            lines.add(line.toString());
        }
        return lines;
    }

    private float width(String text, PDFont font, float size) throws IOException {
        return font.getStringWidth(printable(text, font)) / 1000 * size;
    }

    /** Characters the font cannot draw become "?" (only the built-in fallback font lacks many). */
    private static String printable(String text, PDFont font) {
        StringBuilder out = new StringBuilder(text.length());
        text.codePoints().forEach(cp -> {
            String ch = new String(Character.toChars(cp));
            try {
                font.encode(ch);
                out.append(ch);
            } catch (IOException | IllegalArgumentException e) {
                out.append('?');
            }
        });
        return out.toString();
    }
}
