package com.analytics.analyticsservice.query;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * One page of a data source's rows. Every part is optional except paging.
 *
 * @param page    zero-based page number
 * @param size    rows per page
 * @param sort    up to 3 sort columns, applied in order
 * @param search  free text matched (case-insensitively) against every column
 * @param filters conditions that must all hold
 */
public record TableRequest(
        @Min(0) int page,
        @Min(1) @Max(500) int size,
        @Valid @Size(max = 3) List<Sort> sort,
        @Size(max = 200) String search,
        @Valid @Size(max = 20) List<Filter> filters) {

    public TableRequest {
        sort = sort == null ? List.of() : List.copyOf(sort);
        filters = filters == null ? List.of() : List.copyOf(filters);
    }

    public record Sort(@NotBlank String column, @NotNull Direction direction) {
    }

    public enum Direction { ASC, DESC }

    /**
     * @param value  the value for single-value operators
     * @param values the values for IN (at most 100)
     */
    public record Filter(@NotBlank String column, @NotNull Operator operator, @Size(max = 500) String value,
                         @Size(max = 100) List<@Size(max = 500) String> values) {
    }

    public enum Operator {
        EQ, NE, GT, GTE, LT, LTE, CONTAINS, NOT_CONTAINS, STARTS_WITH, IN, IS_NULL, NOT_NULL
    }
}
