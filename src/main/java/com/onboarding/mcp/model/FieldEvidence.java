package com.onboarding.mcp.model;

import java.util.List;

/**
 * Supporting source URLs and confidence rating for an extracted field.
 */
public record FieldEvidence(
        String field,
        List<String> sources,
        Confidence confidence
) {
    public FieldEvidence {
        sources = sources != null ? List.copyOf(sources) : List.of();
    }
}
