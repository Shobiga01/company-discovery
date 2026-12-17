package com.onboarding.mcp.research;

import com.onboarding.mcp.model.CompanyInfo;
import com.onboarding.mcp.model.EnrichmentResult;
import com.onboarding.mcp.model.FieldEvidence;
import com.onboarding.mcp.model.Product;
import java.util.List;


public record LlmEnrichmentOutput(
        CompanyInfo company,
        List<Product> products,
        List<RawFieldEvidence> evidence
) {
    public record RawFieldEvidence(
            String field,
            List<String> sources
    ) {
    }

    public EnrichmentResult toEnrichmentResult() {
        List<FieldEvidence> mappedEvidence = evidence == null
                ? List.of()
                : evidence.stream()
                        .filter(e -> e != null)
                        .map(e -> new FieldEvidence(e.field(), e.sources()))
                        .toList();
        return new EnrichmentResult(company, products, mappedEvidence);
    }
}
