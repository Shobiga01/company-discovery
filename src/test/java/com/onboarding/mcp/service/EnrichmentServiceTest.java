package com.onboarding.mcp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.onboarding.mcp.api.EnrichResponse;
import com.onboarding.mcp.config.McpToolsProperties;
import com.onboarding.mcp.model.BusinessModel;
import com.onboarding.mcp.model.CompanyInfo;
import com.onboarding.mcp.model.CompanySize;
import com.onboarding.mcp.model.CompanyType;
import com.onboarding.mcp.model.EnrichmentResult;
import com.onboarding.mcp.model.FieldEvidence;
import com.onboarding.mcp.model.Industry;
import com.onboarding.mcp.model.Product;
import com.onboarding.mcp.model.ProductType;
import com.onboarding.mcp.research.CompanyResearcher;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class EnrichmentServiceTest {

    private final DomainResolver domainResolver = new DomainResolver();
    private final EnrichmentValidator validator = new EnrichmentValidator();
    private final McpToolsProperties properties = new McpToolsProperties(
            new McpToolsProperties.Prompts("classpath:/prompts/", "v1"),
            new McpToolsProperties.Limits(6, 4, Duration.ofSeconds(30)),
            new McpToolsProperties.Cache(Duration.ofDays(14), 100),
            new McpToolsProperties.Search(
                    new McpToolsProperties.Tavily("https://api.tavily.com", "tvly_test", 5, "basic", Duration.ofSeconds(10))
            ),
            new McpToolsProperties.Fetch(
                    Duration.ofSeconds(5), Duration.ofSeconds(10), 1_048_576, 3, 8000, 15, "TestBot"
            )
    );

    @Test
    void cachesMeaningfulResultByNormalizedDomain() {
        Cache<String, EnrichmentResult> cache = Caffeine.newBuilder().maximumSize(100).build();
        CompanyResearcher researcher = mock(CompanyResearcher.class);
        when(researcher.id()).thenReturn("gemini-tools");
        EnrichmentResult sample = new EnrichmentResult(
                new CompanyInfo(
                        "C1X, Inc.",
                        "c1exchange.com",
                        "C1X develops advertising and marketing technology platforms.",
                        Industry.ADVERTISING_TECHNOLOGY,
                        "MarTech",
                        "India",
                        "Pune",
                        List.of("India", "United States"),
                        CompanyType.SAAS,
                        CompanySize.SIZE_51_200,
                        BusinessModel.B2B
                ),
                List.of(new Product("AI Campaign Builder", "Automates ad campaigns.", ProductType.PRODUCT)),
                List.of(new FieldEvidence("company.description", List.of("https://c1exchange.com")))
        );
        when(researcher.research("c1exchange.com")).thenReturn(sample);

        EnrichmentService service = new EnrichmentService(
                domainResolver, validator, cache, researcher, properties, "gemini-2.5-flash");

        EnrichResponse first = service.enrich("jane@c1exchange.com");
        EnrichResponse second = service.enrich("bob@C1EXCHANGE.COM");

        assertThat(first.meta().cached()).isFalse();
        assertThat(first.meta().provider()).isEqualTo("gemini-tools");
        assertThat(first.meta().model()).isEqualTo("gemini-2.5-flash");
        assertThat(first.company().name()).isEqualTo("C1X, Inc.");

        assertThat(second.meta().cached()).isTrue();
        assertThat(second.company().name()).isEqualTo("C1X, Inc.");
        EnrichResponse byDomain = service.enrichByDomain("C1EXCHANGE.COM");
        assertThat(byDomain.meta().cached()).isTrue();
        verify(researcher, times(1)).research("c1exchange.com");
    }

    @Test
    void doesNotCacheEmptyResultReturnedByResearcher() {
        Cache<String, EnrichmentResult> cache = Caffeine.newBuilder().maximumSize(100).build();
        CompanyResearcher researcher = mock(CompanyResearcher.class);
        when(researcher.id()).thenReturn("gemini-tools");
        when(researcher.research("c1exchange.com")).thenReturn(EnrichmentResult.empty("c1exchange.com"));

        EnrichmentService service = new EnrichmentService(
                domainResolver, validator, cache, researcher, properties, "gemini-2.5-flash");

        EnrichResponse response = service.enrich("jane@c1exchange.com");

        assertThat(response.company().name()).isNull();
        assertThat(cache.getIfPresent("c1exchange.com")).isNull();
    }
}
