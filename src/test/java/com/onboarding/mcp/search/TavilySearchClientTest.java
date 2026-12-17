package com.onboarding.mcp.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.onboarding.mcp.exception.SearchException;
import com.onboarding.mcp.model.SearchHit;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class TavilySearchClientTest {

    @Test
    void searchesTavilyAndFiltersInvalidUrls() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        String longSnippet = "A".repeat(TavilySearchClient.MAX_SNIPPET_LENGTH + 150);
        String tavilyResponse = """
                {
                  "results": [
                    {
                      "title": "C1X Official Site",
                      "url": "https://c1exchange.com/",
                      "content": "%s"
                    },
                    {
                      "title": "Bad Scheme",
                      "url": "javascript:alert(1)",
                      "content": "Should be filtered out"
                    }
                  ]
                }
                """.formatted(longSnippet);

        server.expect(requestTo("https://api.tavily.com/search"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer tvly_test_key"))
                .andExpect(jsonPath("$.query").value("c1exchange.com products"))
                .andExpect(jsonPath("$.search_depth").value("basic"))
                .andExpect(jsonPath("$.max_results").value(5))
                .andExpect(jsonPath("$.include_answer").value(false))
                .andRespond(withSuccess(tavilyResponse, MediaType.APPLICATION_JSON));

        TavilySearchClient client = new TavilySearchClient(
                builder, "https://api.tavily.com", "tvly_test_key", 5, "basic");

        List<SearchHit> hits = client.search("  c1exchange.com   products ");

        server.verify();
        assertThat(hits).hasSize(1);
        assertThat(hits.getFirst().title()).isEqualTo("C1X Official Site");
        assertThat(hits.getFirst().url()).isEqualTo("https://c1exchange.com/");
        assertThat(hits.getFirst().snippet()).hasSize(TavilySearchClient.MAX_SNIPPET_LENGTH);
    }

    @Test
    void clampsMaxResultsAndRejectsBlankQueryOrMissingKey() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.tavily.com/search"))
                .andExpect(jsonPath("$.max_results").value(TavilySearchClient.MAX_RESULTS_LIMIT))
                .andRespond(withSuccess("{\"results\":[]}", MediaType.APPLICATION_JSON));

        TavilySearchClient client = new TavilySearchClient(
                builder, "https://api.tavily.com", "tvly_test_key", 5, "basic");
        assertThat(client.search("stripe.com", 50)).isEmpty();
        server.verify();

        assertThatThrownBy(() -> client.search("   "))
                .isInstanceOf(SearchException.class)
                .hasMessageContaining("blank");

        TavilySearchClient unconfigured = new TavilySearchClient(
                RestClient.builder(), "https://api.tavily.com", "not-configured", 5, "basic");
        assertThatThrownBy(() -> unconfigured.search("stripe.com"))
                .isInstanceOf(SearchException.class)
                .hasMessageContaining("TAVILY_API_KEY");
    }

    @Test
    void wrapsUpstreamHttpFailuresInSearchException() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.tavily.com/search"))
                .andRespond(withServerError());

        TavilySearchClient client = new TavilySearchClient(
                builder, "https://api.tavily.com", "tvly_test_key", 5, "basic");

        assertThatThrownBy(() -> client.search("c1exchange.com"))
                .isInstanceOf(SearchException.class);
    }

    @Test
    void extractsRenderedTextFromTavilyExtractAndFailsSoftlyOnError() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.tavily.com/extract"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.urls[0]").value("https://spa-site.example.com"))
                .andRespond(withSuccess(
                        "{\"results\":[{\"url\":\"https://spa-site.example.com\",\"raw_content\":\"Rendered SPA content\"}]}",
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.tavily.com/extract"))
                .andRespond(withServerError());

        TavilySearchClient client = new TavilySearchClient(
                builder, "https://api.tavily.com", "tvly_test_key", 5, "basic");

        Optional<String> extracted = client.extractRenderedText("https://spa-site.example.com");
        Optional<String> failed = client.extractRenderedText("https://spa-site.example.com");

        server.verify();
        assertThat(extracted).contains("Rendered SPA content");
        assertThat(failed).isEmpty();
    }
}
