package com.onboarding.mcp.api;

import com.onboarding.mcp.model.CompanyInfo;
import com.onboarding.mcp.model.EnrichmentResult;
import com.onboarding.mcp.model.FieldEvidence;
import com.onboarding.mcp.model.Product;
import java.util.List;


public record EnrichResponse(
        String domain,
        CompanyInfo company,
        List<Product> products,
        List<FieldEvidence> evidence,
        EnrichmentMeta meta
) {
    public static EnrichResponse from(String domain, EnrichmentResult result, EnrichmentMeta meta) {
        return new EnrichResponse(
                domain,
                result.company(),
                result.products(),
                result.evidence(),
                meta
        );
    }
}
