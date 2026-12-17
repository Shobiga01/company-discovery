package com.onboarding.mcp.model;

import java.util.List;

/**
 * Structured company profile extracted during domain enrichment.
 */
public record CompanyInfo(
        String name,
        String domain,
        String description,
        Industry industry,
        String subIndustry,
        String headquartersCountry,
        String headquartersCity,
        List<String> operatingRegions,
        CompanyType companyType,
        CompanySize companySize,
        BusinessModel businessModel
) {
    public CompanyInfo {
        operatingRegions = operatingRegions != null ? List.copyOf(operatingRegions) : List.of();
    }
}
