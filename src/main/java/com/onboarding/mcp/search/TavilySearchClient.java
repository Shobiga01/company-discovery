package com.onboarding.mcp.search;

import com.onboarding.mcp.config.McpToolsProperties;
import com.onboarding.mcp.exception.SearchException;
import com.onboarding.mcp.model.SearchHit;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * {@link SearchClient} and {@link RenderedPageExtractor} backed by Tavily's {@code /search}
 * and {@code /extract} HTTP APIs.
 */
@Component
public class TavilySearchClient implements SearchClient, RenderedPageExtractor {

    private static final Logger log = LoggerFactory.getLogger(TavilySearchClient.class);

    static final int MAX_QUERY_LENGTH = 400;
    static final int MAX_RESULTS_LIMIT = 10;
    static final int MAX_SNIPPET_LENGTH = 1200;

    private final RestClient restClient;
    private final String apiKey;
    private final int defaultMaxResults;
    private final String searchDepth;

    @Autowired
    public TavilySearchClient(
            RestClient.Builder restClientBuilder,
            McpToolsProperties properties
    ) {
        this(
                configureBuilder(restClientBuilder, properties),
                properties.search().tavily().baseUrl(),
                properties.search().tavily().apiKey(),
                properties.search().tavily().maxResults(),
                properties.search().tavily().searchDepth()
        );
    }

    TavilySearchClient(
            RestClient.Builder builder,
            String baseUrl,
            String apiKey,
            int defaultMaxResults,
            String searchDepth
    ) {
        String normalizedBaseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.restClient = builder
                .baseUrl(normalizedBaseUrl)
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .build();
        this.apiKey = apiKey;
        this.defaultMaxResults = clampMaxResults(defaultMaxResults);
        this.searchDepth = searchDepth;
    }

    @Override
    public List<SearchHit> search(String query) {
        return search(query, defaultMaxResults);
    }

    @Override
    public List<SearchHit> search(String query, int maxResults) {
        String normalizedQuery = normalizeQuery(query);
        requireApiKey();
        int clampedResults = clampMaxResults(maxResults);

        TavilySearchRequest request = new TavilySearchRequest(
                normalizedQuery,
                searchDepth,
                clampedResults,
                false,
                false,
                false
        );

        TavilySearchResponse response;
        try {
            response = restClient.post()
                    .uri("/search")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                    .body(request)
                    .retrieve()
                    .body(TavilySearchResponse.class);
        } catch (RestClientException ex) {
            log.error("Tavily /search request failed: {}", ex.getMessage());
            throw new SearchException("Web search request failed", ex);
        }

        if (response == null || response.results() == null || response.results().isEmpty()) {
            return List.of();
        }

        List<SearchHit> hits = new ArrayList<>();
        for (TavilyResult result : response.results()) {
            if (result == null || !isHttpUrl(result.url())) {
                continue;
            }
            String title = sanitizeText(result.title(), 200);
            String snippet = sanitizeText(result.content(), MAX_SNIPPET_LENGTH);
            hits.add(new SearchHit(title, result.url().trim(), snippet));
        }
        return List.copyOf(hits);
    }

    @Override
    public Optional<String> extractRenderedText(String url) {
        if (!isConfigured() || !isHttpUrl(url)) {
            return Optional.empty();
        }

        TavilyExtractRequest request = new TavilyExtractRequest(List.of(url.trim()), "basic", false);
        try {
            TavilyExtractResponse response = restClient.post()
                    .uri("/extract")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                    .body(request)
                    .retrieve()
                    .body(TavilyExtractResponse.class);

            if (response == null || response.results() == null || response.results().isEmpty()) {
                return Optional.empty();
            }
            String rawContent = response.results().getFirst().raw_content();
            if (rawContent == null || rawContent.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(rawContent.trim());
        } catch (RestClientException ex) {
            log.warn("Tavily /extract fallback failed for url={}: {}", url, ex.getMessage());
            return Optional.empty();
        }
    }

    private void requireApiKey() {
        if (!isConfigured()) {
            throw new SearchException("TAVILY_API_KEY is not configured");
        }
    }

    private boolean isConfigured() {
        return apiKey != null && !apiKey.isBlank() && !"not-configured".equals(apiKey);
    }

    private String normalizeQuery(String query) {
        if (query == null || query.isBlank()) {
            throw new SearchException("Search query must not be blank");
        }
        String collapsed = query.trim().replaceAll("\\s+", " ");
        return collapsed.length() <= MAX_QUERY_LENGTH
                ? collapsed
                : collapsed.substring(0, MAX_QUERY_LENGTH).trim();
    }

    private int clampMaxResults(int requested) {
        if (requested <= 0) {
            return 5;
        }
        return Math.min(requested, MAX_RESULTS_LIMIT);
    }

    private boolean isHttpUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return false;
        }
        try {
            URI uri = URI.create(rawUrl.trim());
            String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.ROOT) : "";
            return ("http".equals(scheme) || "https".equals(scheme)) && uri.getHost() != null;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private String sanitizeText(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        String collapsed = value.trim().replaceAll("\\s+", " ");
        if (collapsed.length() <= maxLength) {
            return collapsed;
        }
        return collapsed.substring(0, maxLength).trim();
    }

    private static RestClient.Builder configureBuilder(RestClient.Builder builder, McpToolsProperties properties) {
        Duration timeout = properties.search().tavily().timeout();
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(timeout);
        return builder.requestFactory(requestFactory);
    }

    private record TavilySearchRequest(
            String query,
            String search_depth,
            int max_results,
            boolean include_answer,
            boolean include_raw_content,
            boolean include_images
    ) {
    }

    private record TavilySearchResponse(List<TavilyResult> results) {
    }

    private record TavilyResult(String title, String url, String content) {
    }

    private record TavilyExtractRequest(
            List<String> urls,
            String extract_depth,
            boolean include_images
    ) {
    }

    private record TavilyExtractResponse(List<TavilyExtractResult> results) {
    }

    private record TavilyExtractResult(String url, String raw_content) {
    }
}
