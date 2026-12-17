package com.onboarding.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import com.onboarding.mcp.config.McpToolsProperties;
import com.onboarding.mcp.model.InternalLink;
import com.onboarding.mcp.model.PageContent;
import com.onboarding.mcp.model.SearchHit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class OnboardingMcpApplicationTests {

    @Autowired
    private McpToolsProperties properties;

    @Test
    void contextLoadsAndBindsValidatedProperties() {
        assertThat(properties.search().tavily().baseUrl()).isEqualTo("https://api.tavily.com");
        assertThat(properties.search().tavily().maxResults()).isEqualTo(5);
        assertThat(properties.search().tavily().searchDepth()).isEqualTo("basic");
        assertThat(properties.fetch().maxBytes()).isEqualTo(1_048_576);
        assertThat(properties.fetch().maxRedirects()).isEqualTo(3);
        assertThat(properties.fetch().maxContentChars()).isEqualTo(8000);
        assertThat(properties.fetch().maxInternalLinks()).isEqualTo(15);
    }

    @Test
    void modelsEnforceImmutableCollections() {
        PageContent page = new PageContent(
                "https://c1exchange.com",
                "https://c1exchange.com/",
                200,
                "C1X",
                "AdTech platform",
                null,
                "Main body content",
                List.of(new InternalLink("Products", "https://c1exchange.com/products"))
        );
        SearchHit hit = new SearchHit("C1X", "https://c1exchange.com/", "Snippet");

        assertThat(page.jsonLdBlocks()).isEmpty();
        assertThat(page.internalLinks()).hasSize(1);
        assertThat(hit.url()).isEqualTo("https://c1exchange.com/");
    }
}
