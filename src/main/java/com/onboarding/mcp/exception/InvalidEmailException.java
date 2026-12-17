package com.onboarding.mcp.exception;

/**
 * Thrown when the supplied email address is missing or syntactically invalid.
 */
public class InvalidEmailException extends RuntimeException {
    public InvalidEmailException(String message) {
        super(message);
    }
}
