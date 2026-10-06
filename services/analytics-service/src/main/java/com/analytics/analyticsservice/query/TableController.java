package com.analytics.analyticsservice.query;

import com.analytics.common.datasource.SourceInfo;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Rows of a data source, with paging, sorting, search and filters, all computed on the server. */
@RestController
@RequestMapping("/analytics/sources/{id}")
public class TableController {

    private final ReadySources sources;
    private final QueryEngine engine;

    public TableController(ReadySources sources, QueryEngine engine) {
        this.sources = sources;
        this.engine = engine;
    }

    @PostMapping("/rows")
    public TableResponse rows(@PathVariable UUID id, @Valid @RequestBody TableRequest request,
                              @AuthenticationPrincipal Jwt jwt) {
        ReadySources.ReadySource source = sources.resolve(id, jwt);
        PreparedQuery query = TableQueryBuilder.build(source.parquet(), source.info().columns(), request);
        QueryEngine.Page page = engine.run(query);
        return new TableResponse(source.info().id(), source.info().name(), source.info().columns(), page.rows(),
                request.page(), request.size(), page.totalRows(), source.info().rowCount());
    }

    /**
     * @param totalRows  rows matching the search and filters
     * @param sourceRows all rows in the source
     */
    public record TableResponse(UUID sourceId, String sourceName, List<SourceInfo.Column> columns,
                                List<List<Object>> rows, int page, int size, long totalRows, Long sourceRows) {
    }
}
