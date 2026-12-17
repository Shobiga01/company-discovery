package com.onboarding.mcp.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.onboarding.mcp.api.EnrichResponse;
import com.onboarding.mcp.api.EnrichmentMeta;
import com.onboarding.mcp.config.McpToolsProperties;
import com.onboarding.mcp.model.EnrichmentResult;
import com.onboarding.mcp.research.CompanyResearcher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;


@Service
public class EnrichmentService {

    private static final Logger log = LoggerFactory.getLogger(EnrichmentService.class);

    private final DomainResolver domainResolver;
    private final EnrichmentValidator validator;
    private final Cache<String, EnrichmentResult> cache;
    private final CompanyResearcher researcher;
    private final McpToolsProperties properties;
    private final String configuredModel;

    public EnrichmentService(
            DomainResolver domainResolver,
            EnrichmentValidator validator,
            Cache<String, EnrichmentResult> cache,
            CompanyResearcher researcher,
            McpToolsProperties properties,
            @Value("${spring.ai.google.genai.chat.model:gemini-2.5-flash}") String configuredModel
    ) {
        this.domainResolver = domainResolver;
        this.validator = validator;
        this.cache = cache;
        this.researcher = researcher;
        this.properties = properties;
        this.configuredModel = configuredModel;
    }

  
    public EnrichResponse enrich(String email) {
        String domain = domainResolver.resolveWorkDomain(email);
        return enrichNormalizedDomain(domain, domainResolver.maskEmail(email));
    }

   
    public EnrichResponse enrichByDomain(String rawDomain) {
        String domain = domainResolver.resolveDomain(rawDomain);
        return enrichNormalizedDomain(domain, "-");
    }

    private EnrichResponse enrichNormalizedDomain(String domain, String maskedEmail) {
        String promptVersion = properties.prompts().version();
        String providerId = researcher.id();

        EnrichmentResult cached = cache.getIfPresent(domain);
        if (cached != null) {
            log.info("Enrichment cache hit email={} domain={} provider={} promptVersion={}",
                    maskedEmail, domain, providerId, promptVersion);
            return EnrichResponse.from(
                    domain,
                    cached,
                    new EnrichmentMeta(providerId, configuredModel, promptVersion, true)
            );
        }

        long startNanos = System.nanoTime();
        EnrichmentResult rawResult = researcher.research(domain);
        EnrichmentResult validated = validator.validate(domain, rawResult);
        if (validator.hasMeaningfulData(validated)) {
            cache.put(domain, validated);
        }

        long latencyMs = (System.nanoTime() - startNanos) / 1_000_000;
        log.info("Enrichment completed email={} domain={} provider={} model={} promptVersion={} latencyMs={}",
                maskedEmail, domain, providerId, configuredModel, promptVersion, latencyMs);

        return EnrichResponse.from(
                domain,
                validated,
                new EnrichmentMeta(providerId, configuredModel, promptVersion, false)
        );
    }
}
