package com.onboarding.mcp.research;

import com.onboarding.mcp.config.AiConfig;
import com.onboarding.mcp.config.AiConfig.EnrichmentPromptResources;
import com.onboarding.mcp.config.McpToolsProperties;
import com.onboarding.mcp.fetch.PageFetcher;
import com.onboarding.mcp.model.EnrichmentResult;
import com.onboarding.mcp.search.SearchClient;
import com.onboarding.mcp.service.EnrichmentValidator;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientAttributes;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.ResponseEntity;
import org.springframework.ai.chat.client.advisor.StructuredOutputValidationAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;

/**
 * {@link CompanyResearcher} powered by Gemini ({@code spring-ai-starter-model-google-genai})
 * using Spring AI prompt resources, {@code .responseEntity(EnrichmentResult.class)},
 * {@link StructuredOutputValidationAdvisor}, and per-request {@link ResearchToolSession} limits.
 */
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
    private final ResearchTraceStore traceStore;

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
        this(
                chatClient, prompts, validationAdvisor, searchClient, pageFetcher,
                validator, properties, geminiApiKey, null
        );
    }

    @Autowired
    public ToolBasedResearcher(
            ChatClient chatClient,
            EnrichmentPromptResources prompts,
            StructuredOutputValidationAdvisor validationAdvisor,
            SearchClient searchClient,
            PageFetcher pageFetcher,
            EnrichmentValidator validator,
            McpToolsProperties properties,
            @Value("${spring.ai.google.genai.api-key:not-configured}") String geminiApiKey,
            ResearchTraceStore traceStore
    ) {
        this.chatClient = chatClient;
        this.prompts = prompts;
        this.validationAdvisor = validationAdvisor;
        this.searchClient = searchClient;
        this.pageFetcher = pageFetcher;
        this.validator = validator;
        this.properties = properties;
        this.geminiApiKey = geminiApiKey;
        this.traceStore = traceStore;
    }

    @Override
    public String id() {
        return "gemini-tools";
    }

    @Override
    public EnrichmentResult research(String domain) {
        long startNanos = System.nanoTime();
        if (!isGeminiConfigured()) {
            log.warn("GEMINI_API_KEY is not configured; returning empty enrichment result for domain={}", domain);
            EnrichmentResult empty = EnrichmentResult.empty(domain);
            recordTrace(domain, startNanos, null, List.of(), List.of(), empty);
            return empty;
        }

        int maxSearches = properties.limits().maxSearches();
        int maxFetches = properties.limits().maxFetches();

        SourceRegistry sourceRegistry = new SourceRegistry();
        ResearchToolSession session = new ResearchToolSession(
                searchClient, pageFetcher, sourceRegistry, maxSearches, maxFetches
        );
        TraceCaptureAdvisor traceAdvisor = new TraceCaptureAdvisor();

        EnrichmentResult parsed = null;
        try {
            ResponseEntity<ChatResponse, EnrichmentResult> response = chatClient.prompt()
                    .system(s -> s.text(prompts.system())
                            .param("domain", domain)
                            .param("maxSearches", maxSearches)
                            .param("maxFetches", maxFetches))
                    .user(u -> u.text(prompts.user())
                            .param("domain", domain))
                    .tools(session)
                    .advisors(traceAdvisor, validationAdvisor)
                    .call()
                    .responseEntity(EnrichmentResult.class);
            parsed = response != null ? response.entity() : null;
        } catch (RuntimeException ex) {
            log.warn("Gemini tool-based research failed domain={}: {}", domain, ex.getMessage());
        }

        EnrichmentResult validated = parsed != null
                ? validator.validate(domain, parsed, sourceRegistry)
                : EnrichmentResult.empty(domain);

        log.debug("Gemini research completed domain={} searches={} fetches={} verifiedUrls={}",
                domain, session.searchCallsUsed(), session.fetchCallsUsed(), sourceRegistry.recordedUrls().size());

        recordTrace(
                domain, startNanos, traceAdvisor,
                session.toolCalls(), List.copyOf(sourceRegistry.recordedUrls()), validated
        );
        return validated;
    }

    private void recordTrace(
            String domain,
            long startNanos,
            TraceCaptureAdvisor traceAdvisor,
            List<ResearchTrace.ToolCallTrace> toolCalls,
            List<String> verifiedUrls,
            EnrichmentResult validatedResult
    ) {
        if (traceStore == null) {
            return;
        }
        long latencyMs = (System.nanoTime() - startNanos) / 1_000_000;
        traceStore.record(new ResearchTrace(
                domain,
                Instant.now(),
                latencyMs,
                traceAdvisor != null ? traceAdvisor.systemPrompt : null,
                traceAdvisor != null ? traceAdvisor.userPrompt : null,
                toolCalls,
                verifiedUrls,
                traceAdvisor != null ? traceAdvisor.initialRawOutput : null,
                traceAdvisor != null ? traceAdvisor.repairPrompt : null,
                traceAdvisor != null ? traceAdvisor.repairedRawOutput : null,
                validatedResult
        ));
    }

    private boolean isGeminiConfigured() {
        return geminiApiKey != null && !geminiApiKey.isBlank() && !"not-configured".equals(geminiApiKey);
    }

    /**
     * Captures the rendered prompts and raw model output inside Spring AI's advisor chain
     * (including any repair retry triggered by {@link StructuredOutputValidationAdvisor}).
     */
    private static final class TraceCaptureAdvisor implements CallAdvisor {

        private volatile String systemPrompt;
        private volatile String userPrompt;
        private volatile String initialRawOutput;
        private volatile String repairPrompt;
        private volatile String repairedRawOutput;

        @Override
        public String getName() {
            return "TraceCaptureAdvisor";
        }

        @Override
        public int getOrder() {
            return Ordered.LOWEST_PRECEDENCE - 1;
        }

        @Override
        public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
            String sysText = request.prompt().getSystemMessage() != null
                    ? request.prompt().getSystemMessage().getText() : null;
            String usrText = request.prompt().getUserMessage() != null
                    ? request.prompt().getUserMessage().getText() : null;
            Object outputFormat = request.context().get(ChatClientAttributes.OUTPUT_FORMAT.getKey());
            String fullUserText = (usrText != null && outputFormat != null)
                    ? usrText + System.lineSeparator() + outputFormat
                    : usrText;

            if (this.systemPrompt == null) {
                this.systemPrompt = sysText;
                this.userPrompt = fullUserText;
            } else {
                this.repairPrompt = fullUserText;
            }

            ChatClientResponse response = chain.nextCall(request);
            ChatResponse chatResponse = response.chatResponse();
            String outputText = (chatResponse != null
                    && chatResponse.getResult() != null
                    && chatResponse.getResult().getOutput() != null)
                    ? chatResponse.getResult().getOutput().getText()
                    : null;

            if (chatResponse != null && !chatResponse.hasToolCalls() && outputText != null) {
                if (this.initialRawOutput == null) {
                    this.initialRawOutput = outputText;
                } else {
                    this.repairedRawOutput = outputText;
                }
            }
            return response;
        }
    }
}
