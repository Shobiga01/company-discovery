package com.onboarding.mcp.exception;

/**
 * Thrown when a web search request is invalid or the upstream search provider fails.
 */
public class SearchException extends RuntimeException {
    public SearchException(String message) {
        super(message);
    }

    public SearchException(String message, Throwable cause) {
        super(message, cause);
    }
}
