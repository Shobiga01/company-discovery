package com.onboarding.mcp.research;

import com.onboarding.mcp.model.EnrichmentResult;


public interface CompanyResearcher {

    String id();


    EnrichmentResult research(String domain);
}
