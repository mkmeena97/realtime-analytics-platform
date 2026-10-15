package com.analytics.analyticsservice.query;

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

/** Grouped and summarised data for charts and KPI cards. */
@RestController
@RequestMapping("/analytics/sources/{id}")
public class AggregateController {

    private final ReadySources sources;
    private final QueryEngine engine;

    public AggregateController(ReadySources sources, QueryEngine engine) {
        this.sources = sources;
        this.engine = engine;
    }

    @PostMapping("/aggregate")
    public AggregateResponse aggregate(@PathVariable UUID id, @Valid @RequestBody AggregateRequest request,
                                       @AuthenticationPrincipal Jwt jwt) {
        return aggregate(sources.resolve(id, jwt), request);
    }

    AggregateResponse aggregate(ReadySources.ReadySource source, AggregateRequest request) {
        AggregateQueryBuilder.Built built = AggregateQueryBuilder.build(source.parquet(), source.info().columns(), request);
        QueryEngine.Page page = engine.run(built.query());
        boolean grouped = built.shape().dimension() != null;
        long groups = grouped ? page.totalRows() : 1;
        return new AggregateResponse(source.info().id(), source.info().name(), built.shape().dimension(),
                built.shape().measures(), built.shape().breakdown(), page.rows(), groups,
                grouped && groups > request.limit());
    }

    /**
     * @param rows        one row per group: [dimension value, measure 1, measure 2, ...], or just the
     *                    measures when there is no dimension; with a breakdown, one row per group and
     *                    series: [dimension value, series name, value]
     * @param breakdown   the column the series come from, or null
     * @param totalGroups how many groups exist in total
     * @param truncated   true when more groups exist than were returned (see the request's limit)
     */
    public record AggregateResponse(UUID sourceId, String sourceName, AggregateQueryBuilder.DimensionInfo dimension,
                                    List<AggregateQueryBuilder.MeasureInfo> measures,
                                    AggregateQueryBuilder.DimensionInfo breakdown, List<List<Object>> rows,
                                    long totalGroups, boolean truncated) {
    }
}
