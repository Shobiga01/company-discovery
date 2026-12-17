package com.onboarding.mcp.research;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.onboarding.mcp.config.AiConfig;
import com.onboarding.mcp.config.AiConfig.EnrichmentPromptResources;
import com.onboarding.mcp.config.McpToolsProperties;
import com.onboarding.mcp.fetch.PageFetcher;
import com.onboarding.mcp.model.Confidence;
import com.onboarding.mcp.model.EnrichmentResult;
import com.onboarding.mcp.model.Industry;
import com.onboarding.mcp.model.ProductType;
import com.onboarding.mcp.search.SearchClient;
import com.onboarding.mcp.service.EnrichmentValidator;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.StructuredOutputValidationAdvisor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.core.io.ClassPathResource;

class ToolBasedResearcherTest {

    private final McpToolsProperties properties = new McpToolsProperties(
            new McpToolsProperties.Prompts("classpath:/prompts/", "v1"),
            new McpToolsProperties.Limits(6, 4, Duration.ofSeconds(30)),
            new McpToolsProperties.Cache(Duration.ofDays(14), 1000),
            new McpToolsProperties.Search(
                    new McpToolsProperties.Tavily("https://api.tavily.com", "tvly_test", 5, "basic", Duration.ofSeconds(10))
            ),
            new McpToolsProperties.Fetch(
                    Duration.ofSeconds(5), Duration.ofSeconds(10), 1_048_576, 3, 8000, 15, "TestBot"
            )
    );
    private final AiConfig aiConfig = new AiConfig();
    private final EnrichmentPromptResources prompts = aiConfig.enrichmentPrompts(
            new ClassPathResource("prompts/enrichment/system.v1.st"),
            new ClassPathResource("prompts/enrichment/user.v1.st")
    );
    private final StructuredOutputValidationAdvisor validationAdvisor = aiConfig.enrichmentValidationAdvisor();
    private final EnrichmentValidator validator = new EnrichmentValidator();

    @Test
    void returnsStructuredResultAndCapturesTraceWhenGeminiResponds() {
        String validJson = """
                {
                  "company": {
                    "name": "C1X, Inc.",
                    "domain": "c1exchange.com",
                    "description": "C1X develops advertising technology software.",
                    "industry": "ADVERTISING_TECHNOLOGY",
                    "subIndustry": "MarTech",
                    "headquartersCountry": "India",
                    "headquartersCity": "Pune",
                    "operatingRegions": ["India"],
                    "companyType": "SAAS",
                    "companySize": "SIZE_51_200",
                    "businessModel": "B2B"
                  },
                  "products": [
                    {
                      "name": "AI Campaign Builder",
                      "description": "Automates media planning.",
                      "type": "PRODUCT"
                    }
                  ],
                  "evidence": [
                    {
                      "field": "company.description",
                      "sources": ["https://c1exchange.com/"],
                      "confidence": "HIGH"
                    }
                  ]
                }
                """;

        ChatModel chatModel = mock(ChatModel.class);
        when(chatModel.getOptions()).thenReturn(ToolCallingChatOptions.builder().build());
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(validJson)))));
        ChatClient chatClient = aiConfig.chatClient(ChatClient.builder(chatModel));
        ResearchTraceStore traceStore = new ResearchTraceStore();

        ToolBasedResearcher researcher = new ToolBasedResearcher(
                chatClient, prompts, validationAdvisor,
                mock(SearchClient.class), mock(PageFetcher.class),
                validator, properties, "AIza_test_key", traceStore
        );

        EnrichmentResult result = researcher.research("c1exchange.com");

        assertThat(researcher.id()).isEqualTo("gemini-tools");
        assertThat(result.company().name()).isEqualTo("C1X, Inc.");
        assertThat(result.company().industry()).isEqualTo(Industry.ADVERTISING_TECHNOLOGY);
        assertThat(result.products()).hasSize(1);
        assertThat(result.products().getFirst().type()).isEqualTo(ProductType.PRODUCT);
        // Unvisited URL is stripped and confidence downgraded to LOW by EnrichmentValidator
        assertThat(result.evidence().getFirst().sources()).isEmpty();
        assertThat(result.evidence().getFirst().confidence()).isEqualTo(Confidence.LOW);

        ArgumentCaptor<Prompt> promptCaptor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel, times(1)).call(promptCaptor.capture());
        assertThat(promptCaptor.getValue().getSystemMessage().getText()).contains("c1exchange.com");
        assertThat(promptCaptor.getValue().getUserMessage().getText())
                .contains("c1exchange.com")
                .contains("JSON Schema");

        ResearchTrace trace = traceStore.findByDomain("c1exchange.com").orElseThrow();
        assertThat(trace.systemPrompt()).contains("c1exchange.com");
        assertThat(trace.userPrompt()).contains("JSON Schema");
        assertThat(trace.rawLlmOutput()).contains("C1X, Inc.");
    }

    @Test
    void retriesOnceViaStructuredOutputValidationAdvisorWhenGeminiReturnsMalformedJson() {
        String repairedJson = """
                {
                  "company": {
                    "name": "C1X",
                    "domain": "c1exchange.com",
                    "description": "Advertising technology software company.",
                    "industry": "ADVERTISING_TECHNOLOGY",
                    "subIndustry": null,
                    "headquartersCountry": null,
                    "headquartersCity": null,
                    "operatingRegions": [],
                    "companyType": "SAAS",
                    "companySize": null,
                    "businessModel": "B2B"
                  },
                  "products": [],
                  "evidence": []
                }
                """;

        ChatModel chatModel = mock(ChatModel.class);
        when(chatModel.getOptions()).thenReturn(ToolCallingChatOptions.builder().build());
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage("{bad json")))))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(repairedJson)))));
        ChatClient chatClient = aiConfig.chatClient(ChatClient.builder(chatModel));
        ResearchTraceStore traceStore = new ResearchTraceStore();

        ToolBasedResearcher researcher = new ToolBasedResearcher(
                chatClient, prompts, validationAdvisor,
                mock(SearchClient.class), mock(PageFetcher.class),
                validator, properties, "AIza_test_key", traceStore
        );

        EnrichmentResult result = researcher.research("c1exchange.com");

        assertThat(result.company().name()).isEqualTo("C1X");
        verify(chatModel, times(2)).call(any(Prompt.class));
        ResearchTrace trace = traceStore.findByDomain("c1exchange.com").orElseThrow();
        assertThat(trace.rawLlmOutput()).isEqualTo("{bad json");
        assertThat(trace.repairedRawOutput()).contains("C1X");
    }

    @Test
    void returnsEmptyResultWhenGeminiApiKeyIsMissing() {
        ChatClient chatClient = mock(ChatClient.class);

        ToolBasedResearcher researcher = new ToolBasedResearcher(
                chatClient, prompts, validationAdvisor,
                mock(SearchClient.class), mock(PageFetcher.class),
                validator, properties, "not-configured"
        );

        EnrichmentResult result = researcher.research("c1exchange.com");

        assertThat(result.company().domain()).isEqualTo("c1exchange.com");
        assertThat(result.company().name()).isNull();
        verifyNoInteractions(chatClient);
    }
}
