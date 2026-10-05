package com.analytics.datasource.ingest;

/**
 * A problem with the uploaded file that the user can fix. The message is shown to the user as is,
 * so it must never contain paths, SQL or other internal details.
 */
public class IngestionException extends RuntimeException {

    public IngestionException(String userMessage) {
        super(userMessage);
    }

    public IngestionException(String userMessage, Throwable cause) {
        super(userMessage, cause);
    }
}
