package com.analytics.datasource.web;

import com.analytics.datasource.ingest.IngestionException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Problems the user can fix (a bad file, a wrong API setting): shown to them as is, with 422. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class DataSourceExceptionHandler {

    @ExceptionHandler(IngestionException.class)
    public ProblemDetail userFixable(IngestionException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, e.getMessage());
    }
}
