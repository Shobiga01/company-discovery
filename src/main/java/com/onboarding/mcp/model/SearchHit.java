package com.onboarding.mcp.model;

/**
 * Normalized web search result item returned by {@code searchWeb}.
 */
public record SearchHit(
        String title,
        String url,
        String snippet
) {
}
