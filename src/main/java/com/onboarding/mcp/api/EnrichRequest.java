package com.onboarding.mcp.api;

import jakarta.validation.constraints.NotBlank;

public record EnrichRequest(
        @NotBlank(message = "Email is required") String email
) {
}
