package com.analytics.analyticsservice.query;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * A request that cannot be run as asked, for example an unknown column. Answers 400, and the message
 * is shown to the user as is, so it must never contain SQL or other internal details.
 */
public class InvalidQueryException extends ResponseStatusException {

    public InvalidQueryException(String message) {
        super(HttpStatus.BAD_REQUEST, message);
    }

    @Override
    public String getMessage() {
        return getReason();
    }
}
