package com.onboarding.mcp.model;

/**
 * Result of extracting and validating a corporate domain from an email address via MCP.
 */
public record DomainResolutionResult(
        String domain,
        boolean valid,
        boolean workEmail,
        String message
) {
}
