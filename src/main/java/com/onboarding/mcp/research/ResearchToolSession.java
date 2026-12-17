package com.onboarding.mcp.research;

import com.onboarding.mcp.exception.FetchException;
import com.onboarding.mcp.exception.SearchException;
import com.onboarding.mcp.fetch.PageFetcher;
import com.onboarding.mcp.model.PageContent;
import com.onboarding.mcp.model.SearchHit;
import com.onboarding.mcp.research.ResearchTrace.ToolCallTrace;
import com.onboarding.mcp.search.SearchClient;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/**
 * Per-request tool carrier passed to Gemini {@code ChatClient.tools(...)}.
 * Enforces search/fetch budgets and records every actually observed URL in {@link SourceRegistry}.
 */
public class ResearchToolSession {

    private static final Logger log = LoggerFactory.getLogger(ResearchToolSession.class);

    private final SearchClient searchClient;
    private final PageFetcher pageFetcher;
    private final SourceRegistry sourceRegistry;
    private final int maxSearches;
    private final int maxFetches;
    private final AtomicInteger searchCount = new AtomicInteger();
    private final AtomicInteger fetchCount = new AtomicInteger();
    private final AtomicInteger sequence = new AtomicInteger();
    private final List<ToolCallTrace> toolCalls = Collections.synchronizedList(new ArrayList<>());

    public ResearchToolSession(
            SearchClient searchClient,
            PageFetcher pageFetcher,
            SourceRegistry sourceRegistry,
            int maxSearches,
            int maxFetches
    ) {
        this.searchClient = searchClient;
        this.pageFetcher = pageFetcher;
        this.sourceRegistry = sourceRegistry;
        this.maxSearches = maxSearches;
        this.maxFetches = maxFetches;
    }

    @Tool(
            name = "searchWeb",
            description = "Search the public web for company details, products, services, headquarters, "
                    + "headcount, and operating regions. Returns up to 10 results with title, url, and snippet."
    )
    public List<SearchHit> searchWeb(
            @ToolParam(description = "Search query, e.g. 'c1exchange.com products and services'")
            String query,
            @ToolParam(description = "Optional maximum results between 1 and 10; defaults to 5", required = false)
            Integer maxResults
    ) {
        int seq = sequence.incrementAndGet();
        long startNanos = System.nanoTime();
        String argsSummary = "query=" + query + ", maxResults=" + maxResults;
        int current = searchCount.incrementAndGet();
        if (current > maxSearches) {
            log.info("Search tool call limit reached limit={}", maxSearches);
            recordTrace(seq, "searchWeb", argsSummary, startNanos, "LIMIT_REACHED (max " + maxSearches + ")", List.of());
            return List.of(new SearchHit(
                    "Search limit reached",
                    "",
                    "Search tool limit reached (max " + maxSearches + "). Answer using the information already collected."
            ));
        }

        try {
            List<SearchHit> hits = maxResults != null
                    ? searchClient.search(query, maxResults)
                    : searchClient.search(query);
            List<String> urls = hits.stream()
                    .map(SearchHit::url)
                    .filter(u -> u != null && !u.isBlank())
                    .toList();
            hits.forEach(hit -> sourceRegistry.recordUrl(hit.url()));
            recordTrace(seq, "searchWeb", argsSummary, startNanos, "hits=" + hits.size(), urls);
            return hits;
        } catch (SearchException ex) {
            log.warn("searchWeb tool error: {}", ex.getMessage());
            recordTrace(seq, "searchWeb", argsSummary, startNanos, "SEARCH_ERROR: " + ex.getMessage(), List.of());
            return List.of(new SearchHit("Search unavailable", "", "SEARCH_ERROR: " + ex.getMessage()));
        }
    }

    @Tool(
            name = "fetchPage",
            description = "Safely fetch a public http/https web page and return its title, meta description, "
                    + "JSON-LD blocks, cleaned text content, and ranked internal links."
    )
    public PageContent fetchPage(
            @ToolParam(description = "Full public http or https URL to fetch")
            String url
    ) {
        int seq = sequence.incrementAndGet();
        long startNanos = System.nanoTime();
        String argsSummary = "url=" + url;
        int current = fetchCount.incrementAndGet();
        if (current > maxFetches) {
            log.info("Fetch tool call limit reached limit={}", maxFetches);
            recordTrace(seq, "fetchPage", argsSummary, startNanos, "LIMIT_REACHED (max " + maxFetches + ")", List.of());
            return new PageContent(
                    url, url, 0, "Fetch limit reached", "", List.of(),
                    "Fetch tool limit reached (max " + maxFetches + "). Answer using the information already collected.",
                    List.of()
            );
        }

        try {
            PageContent page = pageFetcher.fetch(url);
            sourceRegistry.recordUrl(page.requestedUrl());
            sourceRegistry.recordUrl(page.finalUrl());
            List<String> urls = new ArrayList<>();
            if (page.requestedUrl() != null) urls.add(page.requestedUrl());
            if (page.finalUrl() != null && !page.finalUrl().equals(page.requestedUrl())) urls.add(page.finalUrl());
            recordTrace(
                    seq,
                    "fetchPage",
                    argsSummary,
                    startNanos,
                    "status=" + page.statusCode() + ", contentChars=" + page.content().length()
                            + ", internalLinks=" + page.internalLinks().size(),
                    urls
            );
            return page;
        } catch (FetchException ex) {
            log.warn("fetchPage tool error url={}: {}", url, ex.getMessage());
            recordTrace(seq, "fetchPage", argsSummary, startNanos, "FETCH_ERROR: " + ex.getMessage(), List.of());
            return new PageContent(
                    url, url, 0, "Fetch error", "", List.of(),
                    "FETCH_ERROR: " + ex.getMessage(),
                    List.of()
            );
        }
    }

    public int searchCallsUsed() {
        return Math.min(searchCount.get(), maxSearches);
    }

    public int fetchCallsUsed() {
        return Math.min(fetchCount.get(), maxFetches);
    }

    public List<ToolCallTrace> toolCalls() {
        synchronized (toolCalls) {
            return List.copyOf(toolCalls);
        }
    }

    private void recordTrace(
            int seq,
            String toolName,
            String arguments,
            long startNanos,
            String resultSummary,
            List<String> urls
    ) {
        long latencyMs = (System.nanoTime() - startNanos) / 1_000_000;
        toolCalls.add(new ToolCallTrace(seq, toolName, arguments, latencyMs, resultSummary, List.copyOf(urls)));
    }
}
