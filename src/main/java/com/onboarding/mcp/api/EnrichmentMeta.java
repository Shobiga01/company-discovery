package com.onboarding.mcp.api;


public record EnrichmentMeta(
        String provider,
        String model,
        String promptVersion,
        boolean cached
) {
}
