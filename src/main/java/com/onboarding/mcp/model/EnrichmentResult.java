package com.onboarding.mcp.model;

import java.util.List;

/**
 * Complete enrichment output returned by company research.
 */
public record EnrichmentResult(
        CompanyInfo company,
        List<Product> products,
        List<FieldEvidence> evidence
) {
    public EnrichmentResult {
        products = products != null ? List.copyOf(products) : List.of();
        evidence = evidence != null ? List.copyOf(evidence) : List.of();
    }

    /**
     * Returns an empty enrichment result when no reliable company data can be confirmed.
     */
    public static EnrichmentResult empty(String domain) {
        return new EnrichmentResult(
                new CompanyInfo(null, domain, null, null, null, null, null, List.of(), null, null, null),
                List.of(),
                List.of()
        );
    }
}
