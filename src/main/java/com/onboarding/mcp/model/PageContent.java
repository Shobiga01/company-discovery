package com.onboarding.mcp.model;

import java.util.List;

/**
 * Structured, sanitized representation of a fetched public web page returned by {@code fetchPage}.
 */
public record PageContent(
        String requestedUrl,
        String finalUrl,
        int statusCode,
        String title,
        String metaDescription,
        List<String> jsonLdBlocks,
        String content,
        List<InternalLink> internalLinks
) {
    public PageContent {
        jsonLdBlocks = jsonLdBlocks != null ? List.copyOf(jsonLdBlocks) : List.of();
        internalLinks = internalLinks != null ? List.copyOf(internalLinks) : List.of();
    }
}
