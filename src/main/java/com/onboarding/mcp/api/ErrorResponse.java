package com.onboarding.mcp.api;

import java.time.Instant;

/**
 * Standard API error payload.
 */
public record ErrorResponse(
        String code,
        String message,
        Instant timestamp
) {
    public static ErrorResponse of(String code, String message) {
        return new ErrorResponse(code, message, Instant.now());
    }
}
