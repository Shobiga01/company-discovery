package com.onboarding.mcp.model;

import java.util.List;


public record FieldEvidence(
        String field,
        List<String> sources,
        List<String> unverifiedSources
) {
    public FieldEvidence {
        sources = sources != null ? List.copyOf(sources) : List.of();
        unverifiedSources = unverifiedSources != null ? List.copyOf(unverifiedSources) : List.of();
    }

    public FieldEvidence(String field, List<String> sources) {
        this(field, sources, List.of());
    }
}
