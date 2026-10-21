package com.analytics.alert.report;

import com.analytics.alert.report.ReportContent.Loaded;
import com.analytics.alert.report.ReportDataClient.ReportDataException;
import com.analytics.common.security.CurrentUser;
import com.analytics.common.web.NotFoundException;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Downloads a whole dashboard as PDF or Excel. Anyone who can open the dashboard can download it:
 * its owner, or someone it was shared with (then with the owner's data, as on screen).
 */
@RestController
public class DashboardExportController {

    private final ReportDataClient data;
    private final ReportContent content;
    private final Clock clock;

    public DashboardExportController(ReportDataClient data, ReportContent content, Clock clock) {
        this.data = data;
        this.content = content;
        this.clock = clock;
    }

    /**
     * @param zone the viewer's time zone, for the date printed on the file
     */
    @GetMapping("/reports/dashboards/{id}/export")
    public ResponseEntity<byte[]> export(@PathVariable UUID id, @RequestParam(defaultValue = "pdf") String format,
                                         @RequestParam(defaultValue = "UTC") String zone, @AuthenticationPrincipal Jwt jwt) {
        String type = format.strip().toLowerCase(Locale.ROOT);
        if (!type.equals("pdf") && !type.equals("xlsx")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose pdf or xlsx.");
        }
        ZoneId timeZone;
        try {
            timeZone = ZoneId.of(zone);
        } catch (DateTimeException e) {
            timeZone = ZoneId.of("UTC");
        }
        JsonNode viewable;
        try {
            viewable = data.viewable(CurrentUser.from(jwt).id(), id);
        } catch (ReportDataException e) {
            if (e.kind() == ReportDataException.Kind.NOT_FOUND) {
                throw new NotFoundException("Dashboard not found.");
            }
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The dashboard cannot be loaded right now. Please try again shortly.");
        }
        JsonNode dashboard = viewable.path("dashboard");
        String name = dashboard.path("name").asString("Dashboard");
        List<Loaded> charts = content.load(viewable.path("ownerId").asString(), dashboard);
        Instant now = clock.instant();

        byte[] file;
        MediaType mediaType;
        if (type.equals("pdf")) {
            file = DashboardPdf.render(content.report(name, charts), now, timeZone);
            mediaType = MediaType.APPLICATION_PDF;
        } else {
            file = DashboardWorkbook.render(name, charts, now, timeZone);
            mediaType = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        }
        String fileName = safeName(name) + " " + LocalDate.ofInstant(now, timeZone) + "." + type;
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(fileName, StandardCharsets.UTF_8).build().toString())
                .body(file);
    }

    static String safeName(String name) {
        String clean = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "").strip();
        if (clean.isEmpty()) {
            return "dashboard";
        }
        return clean.length() > 100 ? clean.substring(0, 100).strip() : clean;
    }
}
