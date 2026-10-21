package com.analytics.datasource.source;

import com.analytics.common.security.CurrentUser;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Data sources of the signed-in user. Every lookup is filtered by owner: another user's source
 * answers 404, exactly like one that does not exist. Viewers can read; Analysts and Admins can
 * upload, discard originals and delete.
 */
@RestController
@RequestMapping("/datasources")
public class DataSourceController {

    private static final String CAN_EDIT = "hasAnyRole('ADMIN', 'ANALYST')";

    private final DataSourceService service;

    public DataSourceController(DataSourceService service) {
        this.service = service;
    }

    @GetMapping
    public List<DataSourceResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return service.list(CurrentUser.from(jwt).id()).stream().map(DataSourceResponse::summary).toList();
    }

    @GetMapping("/{id}")
    public DataSourceResponse get(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return DataSourceResponse.detail(service.getWithColumns(CurrentUser.from(jwt).id(), id));
    }

    /**
     * Uploads a CSV, Excel, JSON, Word (.docx), Markdown or text file. Responds 202 at once; poll the source until its status is
     * READY or FAILED.
     *
     * @param keepOriginal keep a copy of the uploaded file after conversion (default: discard it)
     * @param sheet        Excel only: the sheet to read (default: the first sheet)
     * @param table        Word and Markdown only: the table to read, 1 for the first (default: the first
     *                     table with data)
     */
    @PostMapping(path = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize(CAN_EDIT)
    public DataSourceResponse upload(@RequestParam("file") MultipartFile file,
                                     @RequestParam(name = "name", required = false) String name,
                                     @RequestParam(name = "keepOriginal", defaultValue = "false") boolean keepOriginal,
                                     @RequestParam(name = "sheet", required = false) String sheet,
                                     @RequestParam(name = "table", required = false) String table,
                                     @AuthenticationPrincipal Jwt jwt) throws IOException {
        return DataSourceResponse.detail(service.upload(CurrentUser.from(jwt).id(), file, name, keepOriginal,
                sheet != null && !sheet.isBlank() ? sheet : table));
    }

    @GetMapping("/{id}/original")
    public ResponseEntity<InputStreamResource> downloadOriginal(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt)
            throws IOException {
        DataSourceService.Download download = service.openOriginal(CurrentUser.from(jwt).id(), id);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(download.filename(), StandardCharsets.UTF_8).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(new InputStreamResource(download.content()));
    }

    /** Permanently deletes the kept original file; the converted data stays usable. */
    @DeleteMapping("/{id}/original")
    @PreAuthorize(CAN_EDIT)
    public DataSourceResponse discardOriginal(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) throws IOException {
        return DataSourceResponse.summary(service.discardOriginal(CurrentUser.from(jwt).id(), id));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(CAN_EDIT)
    public void delete(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) throws IOException {
        service.delete(CurrentUser.from(jwt).id(), id);
    }

    public record ColumnResponse(String name, ColumnType type) {
    }

    public record DataSourceResponse(UUID id, String name, DataSource.Type type, DataSource.Status status,
                                     DataSource.FileFormat format, String originalFilename, Long sizeBytes,
                                     Long rowCount, boolean keepOriginal, boolean originalAvailable,
                                     String errorMessage, List<ColumnResponse> columns,
                                     Integer refreshIntervalSeconds, Instant lastRefreshAt, Instant nextRefreshAt,
                                     DataSource.RefreshStatus lastRefreshStatus, String lastRefreshError,
                                     Instant lastChangedAt, Instant createdAt, Instant updatedAt,
                                     boolean hookEnabled, String hookTokenHint, DataSource.PushMode pushMode,
                                     Instant lastPushAt) {

        public static DataSourceResponse summary(DataSource s) {
            return of(s, null);
        }

        public static DataSourceResponse detail(DataSource s) {
            return of(s, s.getColumns().stream().map(c -> new ColumnResponse(c.getName(), c.getDataType())).toList());
        }

        private static DataSourceResponse of(DataSource s, List<ColumnResponse> columns) {
            return new DataSourceResponse(s.getId(), s.getName(), s.getType(), s.getStatus(), s.getFileFormat(),
                    s.getOriginalFilename(), s.getSizeBytes(), s.getRowCount(), s.isKeepOriginal(),
                    s.isOriginalAvailable(), s.getErrorMessage(), columns, s.getRefreshIntervalSeconds(),
                    s.getLastRefreshAt(), s.getNextRefreshAt(), s.getLastRefreshStatus(), s.getLastRefreshError(),
                    s.getLastChangedAt(), s.getCreatedAt(), s.getUpdatedAt(),
                    s.getHookTokenHash() != null, s.getHookTokenHint(), s.getPushMode(), s.getLastPushAt());
        }
    }
}
