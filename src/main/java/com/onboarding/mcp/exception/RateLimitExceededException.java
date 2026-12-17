package com.onboarding.mcp.exception;

/**
 * Thrown when a caller exceeds the configured enrichment rate limit.
 */
public class RateLimitExceededException extends RuntimeException {
    public RateLimitExceededException(String message) {
        super(message);
    }
}
