package com.analytics.common.web;

/**
 * Thrown when a resource does not exist or the current user may not see it.
 * Both cases give the same 404, so responses never reveal whether something exists.
 */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
