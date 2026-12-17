package com.onboarding.mcp.research;

import com.onboarding.mcp.model.EnrichmentResult;

/**
 * Strategy interface for researching a company by its corporate domain.
 */
public interface CompanyResearcher {

    /**
     * Returns the stable researcher identifier (e.g. {@code "gemini-tools"}).
     */
    String id();

    /**
     * Researches {@code domain} and returns structured company, product, and evidence details.
     */
    EnrichmentResult research(String domain);
}
