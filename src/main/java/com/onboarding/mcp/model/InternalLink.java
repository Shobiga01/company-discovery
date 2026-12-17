package com.onboarding.mcp.model;

/**
 * Same-domain internal link discovered on a fetched page (e.g. {@code /about}, {@code /products}).
 */
public record InternalLink(
        String label,
        String url
) {
}
