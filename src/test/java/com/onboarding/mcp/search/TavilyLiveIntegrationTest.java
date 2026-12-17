package com.onboarding.mcp.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.onboarding.mcp.model.SearchHit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Live Tavily connectivity test. Runs automatically when TAVILY_API_KEY is set.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "TAVILY_API_KEY", matches = "^(?!not-configured$).*\\S.*")
class TavilyLiveIntegrationTest {

    @Autowired
    private SearchClient searchClient;

    @Test
    void tavilySearchReturnsResults() {
        List<SearchHit> hits = searchClient.search("stripe.com products", 3);

        assertThat(hits).isNotEmpty();
        assertThat(hits.getFirst().url()).startsWith("http");
    }
}
