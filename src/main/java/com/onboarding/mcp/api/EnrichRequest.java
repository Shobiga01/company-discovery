package com.onboarding.mcp.api;

import jakarta.validation.constraints.NotBlank;

/**
 * Request body for {@code POST /api/enrich}.
 */
public record EnrichRequest(
        @NotBlank(message = "Email is required") String email
) {
}
