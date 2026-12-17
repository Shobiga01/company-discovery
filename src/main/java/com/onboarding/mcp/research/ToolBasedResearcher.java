package com.onboarding.mcp.research;

import com.onboarding.mcp.config.AiConfig.EnrichmentPromptResources;
import com.onboarding.mcp.config.McpToolsProperties;
import com.onboarding.mcp.fetch.PageFetcher;
import com.onboarding.mcp.model.EnrichmentResult;
import com.onboarding.mcp.search.SearchClient;
import com.onboarding.mcp.service.EnrichmentValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ResponseEntity;
import org.springframework.ai.chat.client.advisor.StructuredOutputValidationAdvisor;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;


@Component
public class ToolBasedResearcher implements CompanyResearcher {

    private static final Logger log = LoggerFactory.getLogger(ToolBasedResearcher.class);

    private final ChatClient chatClient;
    private final EnrichmentPromptResources prompts;
    private final StructuredOutputValidationAdvisor validationAdvisor;
    private final SearchClient searchClient;
    private final PageFetcher pageFetcher;
    private final EnrichmentValidator validator;
    private final McpToolsProperties properties;
    private final String geminiApiKey;

    public ToolBasedResearcher(
            ChatClient chatClient,
            EnrichmentPromptResources prompts,
            StructuredOutputValidationAdvisor validationAdvisor,
            SearchClient searchClient,
            PageFetcher pageFetcher,
            EnrichmentValidator validator,
            McpToolsProperties properties,
            @Value("${spring.ai.google.genai.api-key:not-configured}") String geminiApiKey
    ) {
        this.chatClient = chatClient;
        this.prompts = prompts;
        this.validationAdvisor = validationAdvisor;
        this.searchClient = searchClient;
        this.pageFetcher = pageFetcher;
        this.validator = validator;
        this.properties = properties;
        this.geminiApiKey = geminiApiKey;
    }

    @Override
    public String id() {
        return "gemini-tools";
    }

    @Override
    public EnrichmentResult research(String domain) {
        if (!isGeminiConfigured()) {
            log.warn("GEMINI_API_KEY is not configured; returning empty enrichment result for domain={}", domain);
            return EnrichmentResult.empty(domain);
        }

        int maxSearches = properties.limits().maxSearches();
        int maxFetches = properties.limits().maxFetches();

        SourceRegistry sourceRegistry = new SourceRegistry();
        ResearchToolSession session = new ResearchToolSession(
                searchClient, pageFetcher, sourceRegistry, maxSearches, maxFetches
        );

        EnrichmentResult parsed = null;
        try {
            ResponseEntity<ChatResponse, LlmEnrichmentOutput> response = chatClient.prompt()
                    .system(s -> s.text(prompts.system())
                            .param("domain", domain)
                            .param("maxSearches", maxSearches)
                            .param("maxFetches", maxFetches))
                    .user(u -> u.text(prompts.user())
                            .param("domain", domain))
                    .tools(session)
                    .advisors(validationAdvisor)
                    .call()
                    .responseEntity(LlmEnrichmentOutput.class);
            parsed = response != null && response.entity() != null
                    ? response.entity().toEnrichmentResult()
                    : null;
        } catch (RuntimeException ex) {
            log.warn("Gemini tool-based research failed domain={}: {}", domain, ex.getMessage());
        }

        log.debug("Gemini research completed domain={} searches={} fetches={} verifiedUrls={}",
                domain, session.searchCallsUsed(), session.fetchCallsUsed(), sourceRegistry.recordedUrls().size());

        return parsed != null
                ? validator.validate(domain, parsed, sourceRegistry)
                : EnrichmentResult.empty(domain);
    }

    private boolean isGeminiConfigured() {
        return geminiApiKey != null && !geminiApiKey.isBlank() && !"not-configured".equals(geminiApiKey);
    }
}
