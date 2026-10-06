package com.analytics.analyticsservice.query;

import com.analytics.analyticsservice.config.AnalyticsProperties;
import com.analytics.analyticsservice.source.DataSourceClient;
import com.analytics.analyticsservice.source.SourceInfo;
import com.analytics.common.security.CurrentUser;
import com.analytics.common.storage.StorageLayout;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import jakarta.validation.Valid;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/** Rows of a data source, with paging, sorting, search and filters, all computed on the server. */
@RestController
@RequestMapping("/analytics/sources/{id}")
public class TableController {

    private final DataSourceClient sources;
    private final QueryEngine engine;
    private final Path storageDir;

    public TableController(DataSourceClient sources, QueryEngine engine, AnalyticsProperties properties) {
        this.sources = sources;
        this.engine = engine;
        this.storageDir = Path.of(properties.storage().baseDir());
    }

    @PostMapping("/rows")
    public TableResponse rows(@PathVariable UUID id, @Valid @RequestBody TableRequest request,
                              @AuthenticationPrincipal Jwt jwt) {
        SourceInfo source = sources.get(id, jwt.getTokenValue());
        if (!source.isReady()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "FAILED".equals(source.status())
                    ? "This data source failed to process, so it has no data to show."
                    : "This data source is still being processed. Try again in a moment.");
        }
        Path parquet = StorageLayout.dataFile(storageDir, CurrentUser.from(jwt).id(), id);
        if (!Files.isRegularFile(parquet)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "The data for this source is missing. Delete it and upload the file again.");
        }

        TableQueryBuilder.Query query = TableQueryBuilder.build(parquet, source.columns(), request);
        QueryEngine.Page page = engine.run(query);
        return new TableResponse(source.id(), source.name(), source.columns(), page.rows(),
                request.page(), request.size(), page.totalRows(), source.rowCount());
    }

    @ExceptionHandler(InvalidQueryException.class)
    public ProblemDetail invalid(InvalidQueryException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    /**
     * @param totalRows  rows matching the search and filters
     * @param sourceRows all rows in the source
     */
    public record TableResponse(UUID sourceId, String sourceName, List<SourceInfo.Column> columns,
                                List<List<Object>> rows, int page, int size, long totalRows, Long sourceRows) {
    }
}
