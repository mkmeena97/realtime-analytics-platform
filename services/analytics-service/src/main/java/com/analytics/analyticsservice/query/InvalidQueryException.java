package com.analytics.analyticsservice.query;

/** A request that cannot be run as asked, for example an unknown column. The message is shown to the user. */
public class InvalidQueryException extends RuntimeException {

    public InvalidQueryException(String message) {
        super(message);
    }
}
