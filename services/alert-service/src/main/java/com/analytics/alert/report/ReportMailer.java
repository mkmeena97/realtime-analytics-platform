package com.analytics.alert.report;

import com.analytics.alert.report.ReportContent.Block;
import com.analytics.alert.report.ReportContent.Image;
import com.analytics.alert.report.ReportContent.Kpi;
import com.analytics.alert.report.ReportContent.Missing;
import com.analytics.alert.report.ReportContent.Report;
import com.analytics.alert.report.ReportContent.TableBlock;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static org.springframework.web.util.HtmlUtils.htmlEscape;

/**
 * Writes a report email: a header with the dashboard's name and a link to it, number cards in rows,
 * each chart as a picture (embedded, so it shows without loading anything), tables as tables, and a
 * plain-text version for email programs that prefer it.
 */
@Component
public class ReportMailer {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy, HH:mm", Locale.ENGLISH);
    private static final int KPIS_PER_ROW = 3;
    private static final String FONT = "font-family:Segoe UI,Helvetica,Arial,sans-serif;";
    private static final String INK = "#172231";
    private static final String MUTED = "#5B6778";
    private static final String LINE = "#DCE1E8";
    private static final String ACCENT = "#0E6B73";

    private final JavaMailSender mail;
    private final String from;
    private final String publicUrl;

    public ReportMailer(JavaMailSender mail, @Value("${app.alerts.mail-from}") String from,
                        @Value("${app.alerts.public-url}") String publicUrl) {
        this.mail = mail;
        this.from = from;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    public MimeMessage message(Report report, UUID dashboardId, String recipient, String ownerName, String note,
                               Instant at, ZoneId zone, byte[] pdf) throws MessagingException {
        MimeMessage message = mail.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, MimeMessageHelper.MULTIPART_MODE_RELATED, "UTF-8");
        helper.setFrom(from);
        helper.setTo(recipient);
        helper.setSubject(subject(report, at, zone));
        String link = publicUrl + "/dashboards/" + dashboardId;
        helper.setText(text(report, link, ownerName, note, at, zone), html(report, link, ownerName, note, at, zone));
        for (Block block : report.blocks()) {
            if (block instanceof Image image) {
                helper.addInline(image.contentId(), new ByteArrayResource(image.png()), "image/png");
            }
        }
        if (pdf != null) {
            helper.addAttachment(DashboardExportController.safeName(report.dashboardName()) + " "
                    + at.atZone(zone).toLocalDate() + ".pdf", new ByteArrayResource(pdf), "application/pdf");
        }
        return message;
    }

    static String subject(Report report, Instant at, ZoneId zone) {
        return report.dashboardName() + " report, " + DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH).format(at.atZone(zone));
    }

    // ---------- HTML ----------

    String html(Report report, String link, String ownerName, String note, Instant at, ZoneId zone) {
        StringBuilder body = new StringBuilder();
        body.append("<div style=\"background:#F2F4F7;padding:24px 12px;").append(FONT).append("color:").append(INK).append("\">")
                .append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"max-width:640px;margin:0 auto;background:#FFFFFF;border:1px solid ")
                .append(LINE).append(";border-radius:8px\"><tr><td style=\"padding:24px\">");

        body.append("<p style=\"margin:0 0 4px;font-size:13px;color:").append(MUTED).append("\">Report for ")
                .append(htmlEscape(WHEN.format(at.atZone(zone)))).append("</p>")
                .append("<h1 style=\"margin:0 0 12px;font-size:22px;line-height:1.3;font-weight:600\">")
                .append(htmlEscape(report.dashboardName())).append("</h1>");
        if (note != null) {
            body.append("<p style=\"margin:0 0 16px;font-size:15px;line-height:1.5\">").append(htmlEscape(note)).append("</p>");
        }
        body.append(button(link, "Open the dashboard"));

        List<Kpi> kpis = new ArrayList<>();
        for (Block block : report.blocks()) {
            if (block instanceof Kpi kpi) {
                kpis.add(kpi);
                continue;
            }
            flushKpis(body, kpis);
            body.append("<h2 style=\"margin:28px 0 8px;font-size:16px;font-weight:600\">").append(htmlEscape(block.title())).append("</h2>");
            switch (block) {
                case Image image -> body.append("<img src=\"cid:").append(image.contentId()).append("\" width=\"")
                        .append(ChartImages.WIDTH).append("\" alt=\"").append(htmlEscape(image.description()))
                        .append("\" style=\"display:block;width:100%;max-width:").append(ChartImages.WIDTH).append("px;height:auto;border:0\">");
                case TableBlock table -> body.append(table(table));
                case Missing missing -> body.append("<p style=\"margin:0;font-size:14px;color:").append(MUTED).append("\">")
                        .append(htmlEscape(missing.reason())).append("</p>");
                case Kpi ignored -> { /* handled above */ }
            }
        }
        flushKpis(body, kpis);
        if (report.blocks().isEmpty()) {
            body.append("<p style=\"margin:24px 0 0;color:").append(MUTED).append("\">This dashboard has no charts yet.</p>");
        }

        body.append("<p style=\"margin:32px 0 0;padding-top:16px;border-top:1px solid ").append(LINE)
                .append(";font-size:12px;line-height:1.5;color:").append(MUTED).append("\">")
                .append("You get this report because ").append(htmlEscape(ownerName == null ? "a colleague" : ownerName))
                .append(" scheduled it. The numbers are from the time it was sent; open the dashboard for the latest. ")
                .append("<a href=\"").append(htmlEscape(publicUrl + "/reports")).append("\" style=\"color:").append(ACCENT)
                .append("\">Manage reports</a></p>");
        body.append("</td></tr></table></div>");
        return body.toString();
    }

    private static String button(String link, String label) {
        return "<a href=\"" + htmlEscape(link) + "\" style=\"display:inline-block;background:" + ACCENT
                + ";color:#FFFFFF;text-decoration:none;font-size:14px;font-weight:600;padding:9px 16px;border-radius:6px\">"
                + htmlEscape(label) + "</a>";
    }

    private static void flushKpis(StringBuilder body, List<Kpi> kpis) {
        if (kpis.isEmpty()) {
            return;
        }
        body.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"margin-top:24px\">");
        for (int start = 0; start < kpis.size(); start += KPIS_PER_ROW) {
            body.append("<tr>");
            for (int i = start; i < start + KPIS_PER_ROW; i++) {
                body.append("<td width=\"33%\" valign=\"top\" style=\"padding:4px\">");
                if (i < kpis.size()) {
                    Kpi kpi = kpis.get(i);
                    body.append("<div style=\"border:1px solid ").append(LINE).append(";border-radius:6px;padding:12px\">")
                            .append("<div style=\"font-size:13px;color:").append(MUTED).append(";margin-bottom:4px\">")
                            .append(htmlEscape(kpi.title())).append("</div>")
                            .append("<div style=\"font-size:24px;font-weight:600;line-height:1.2\">").append(htmlEscape(kpi.value()))
                            .append("</div></div>");
                }
                body.append("</td>");
            }
            body.append("</tr>");
        }
        body.append("</table>");
        kpis.clear();
    }

    private static String table(TableBlock table) {
        StringBuilder out = new StringBuilder("<table cellpadding=\"0\" cellspacing=\"0\" width=\"100%\" style=\"border-collapse:collapse;font-size:13px\"><tr>");
        for (int c = 0; c < table.header().size(); c++) {
            out.append("<th align=\"").append(c == 0 ? "left" : "right").append("\" style=\"padding:6px 8px;border-bottom:1px solid ")
                    .append(LINE).append(";color:").append(MUTED).append(";font-weight:600\">").append(htmlEscape(table.header().get(c))).append("</th>");
        }
        out.append("</tr>");
        for (List<String> row : table.rows()) {
            out.append("<tr>");
            for (int c = 0; c < row.size(); c++) {
                out.append("<td align=\"").append(c == 0 ? "left" : "right").append("\" style=\"padding:6px 8px;border-bottom:1px solid ")
                        .append(LINE).append("\">").append(htmlEscape(row.get(c))).append("</td>");
            }
            out.append("</tr>");
        }
        out.append("</table>");
        if (table.truncated()) {
            out.append("<p style=\"margin:6px 0 0;font-size:12px;color:").append(MUTED).append("\">Showing the first ")
                    .append(table.rows().size()).append(" rows. Open the dashboard for all of them.</p>");
        }
        return out.toString();
    }

    // ---------- Plain text ----------

    static String text(Report report, String link, String ownerName, String note, Instant at, ZoneId zone) {
        StringBuilder out = new StringBuilder();
        out.append(report.dashboardName()).append("\nReport for ").append(WHEN.format(at.atZone(zone))).append("\n\n");
        if (note != null) {
            out.append(note).append("\n\n");
        }
        for (Block block : report.blocks()) {
            switch (block) {
                case Kpi kpi -> out.append(kpi.title()).append(": ").append(kpi.value()).append('\n');
                case Image image -> out.append(image.title()).append(": see the chart in the dashboard.\n");
                case TableBlock table -> {
                    out.append('\n').append(table.title()).append('\n');
                    out.append(String.join(" | ", table.header())).append('\n');
                    table.rows().forEach(row -> out.append(String.join(" | ", row)).append('\n'));
                    out.append('\n');
                }
                case Missing missing -> out.append(missing.title()).append(": ").append(missing.reason()).append('\n');
            }
        }
        out.append("\nOpen the dashboard: ").append(link).append("\n\n")
                .append("You get this report because ").append(ownerName == null ? "a colleague" : ownerName).append(" scheduled it.\n");
        return out.toString();
    }
}
