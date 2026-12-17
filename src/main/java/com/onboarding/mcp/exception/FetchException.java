package com.onboarding.mcp.exception;

/**
 * Thrown when fetching a public URL fails validation, SSRF checks, or HTTP retrieval.
 */
public class FetchException extends RuntimeException {
    public FetchException(String message) {
        super(message);
    }

    public FetchException(String message, Throwable cause) {
        super(message, cause);
    }
}
