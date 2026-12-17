package com.onboarding.mcp.api;

/**
 * Operational metadata describing how an enrichment response was produced.
 */
public record EnrichmentMeta(
        String provider,
        String model,
        String promptVersion,
        boolean cached
) {
}
