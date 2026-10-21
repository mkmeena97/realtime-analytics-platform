package com.analytics.analyticsservice.export;

import com.analytics.analyticsservice.query.AggregateQueryBuilder;
import com.analytics.analyticsservice.query.AggregateRequest;
import com.analytics.analyticsservice.query.QueryEngine;
import com.analytics.analyticsservice.query.ReadySources;
import com.analytics.analyticsservice.query.TableQueryBuilder;
import com.analytics.analyticsservice.query.TableRequest;
import com.analytics.common.datasource.SourceInfo;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Downloads of a data source's rows (with the table's search, filters and sort) and of a chart's
 * data, as CSV or Excel. The file is written to a temporary file first, so a problem is reported
 * as an error rather than a cut-off download, and removed once it has been sent.
 */
@RestController
@RequestMapping("/analytics/sources/{id}")
public class ExportController {

    /** Excel holds 1,048,576 rows; downloads stop a little below that, CSV included. */
    public static final int MAX_ROWS = 1_000_000;

    private final ReadySources sources;
    private final QueryEngine engine;

    public ExportController(ReadySources sources, QueryEngine engine) {
        this.sources = sources;
        this.engine = engine;
    }

    /** What to download from a table: the same search, filters and sort as on screen, every page. */
    public record TableExport(@Size(max = 3) List<TableRequest.@Valid Sort> sort, @Size(max = 200) String search,
                              @Size(max = 20) List<TableRequest.@Valid Filter> filters) {
    }

    @PostMapping("/rows/export")
    public ResponseEntity<InputStreamResource> rows(@PathVariable UUID id, @RequestParam(defaultValue = "csv") String format,
                                                    @Valid @RequestBody TableExport request, @AuthenticationPrincipal Jwt jwt) {
        ExportFormat type = ExportFormat.parse(format);
        ReadySources.ReadySource source = sources.resolve(id, jwt);
        List<SourceInfo.Column> columns = source.info().columns();
        TableRequest everything = new TableRequest(0, MAX_ROWS + 1, request.sort(), request.search(), request.filters());
        var query = TableQueryBuilder.build(source.parquet(), columns, everything);
        List<String> header = columns.stream().map(SourceInfo.Column::name).toList();
        return write(type, source.info().name(), header, sink -> engine.export(query, sink));
    }

    @PostMapping("/aggregate/export")
    public ResponseEntity<InputStreamResource> aggregate(@PathVariable UUID id, @RequestParam(defaultValue = "csv") String format,
                                                         @RequestParam(required = false) String name,
                                                         @Valid @RequestBody AggregateRequest request, @AuthenticationPrincipal Jwt jwt) {
        ExportFormat type = ExportFormat.parse(format);
        ReadySources.ReadySource source = sources.resolve(id, jwt);
        AggregateQueryBuilder.Built built = AggregateQueryBuilder.build(source.parquet(), source.info().columns(), request);
        List<String> header = new ArrayList<>();
        if (built.shape().dimension() != null) {
            header.add(built.shape().dimension().column());
        }
        if (built.shape().breakdown() != null) {
            header.add(built.shape().breakdown().column());
            header.add(built.shape().measures().getFirst().label());
        } else {
            built.shape().measures().forEach(m -> header.add(m.label()));
        }
        String fileName = name == null || name.isBlank() ? source.info().name() : name;
        return write(type, fileName, header, sink -> engine.export(built.query(), sink));
    }

    private interface Producer {
        long rows(QueryEngine.RowSink sink);
    }

    private ResponseEntity<InputStreamResource> write(ExportFormat format, String name, List<String> header, Producer producer) {
        Path file = null;
        try {
            file = Files.createTempFile("export-", "." + format.extension());
            long written;
            try (ExportWriter writer = ExportWriter.open(format, file, name)) {
                writer.header(header);
                long[] count = {0};
                producer.rows(values -> {
                    if (count[0]++ < MAX_ROWS) {
                        writer.row(values);
                    }
                });
                written = count[0];
            }
            boolean truncated = written > MAX_ROWS;
            ContentDisposition disposition = ContentDisposition.attachment()
                    .filename(fileName(name, format), StandardCharsets.UTF_8).build();
            return ResponseEntity.ok()
                    .contentType(format.mediaType())
                    .contentLength(Files.size(file))
                    .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                    .header("X-Export-Rows", String.valueOf(Math.min(written, MAX_ROWS)))
                    .header("X-Export-Truncated", String.valueOf(truncated))
                    .body(new InputStreamResource(deleteOnClose(file)));
        } catch (IOException e) {
            delete(file);
            throw new UncheckedIOException(e);
        } catch (RuntimeException e) {
            delete(file);
            throw e;
        }
    }

    /** "Sales 2026" → "Sales 2026 2026-10-21.csv"; characters that are not allowed in file names are dropped. */
    static String fileName(String name, ExportFormat format) {
        String clean = name == null ? "" : name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "").strip();
        if (clean.isEmpty()) {
            clean = "data";
        }
        if (clean.length() > 100) {
            clean = clean.substring(0, 100).strip();
        }
        return clean + " " + LocalDate.now() + "." + format.extension();
    }

    private static InputStream deleteOnClose(Path file) throws IOException {
        return new FilterInputStream(Files.newInputStream(file)) {
            @Override
            public void close() throws IOException {
                try {
                    super.close();
                } finally {
                    delete(file);
                }
            }
        };
    }

    private static void delete(Path file) {
        if (file != null) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException ignored) {
                // the temporary folder is cleaned by the system
            }
        }
    }
}
