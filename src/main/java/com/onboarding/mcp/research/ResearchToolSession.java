package com.onboarding.mcp.research;

import com.onboarding.mcp.exception.FetchException;
import com.onboarding.mcp.exception.SearchException;
import com.onboarding.mcp.fetch.PageFetcher;
import com.onboarding.mcp.model.PageContent;
import com.onboarding.mcp.model.SearchHit;
import com.onboarding.mcp.search.SearchClient;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;


public class ResearchToolSession {

    private static final Logger log = LoggerFactory.getLogger(ResearchToolSession.class);

    private final SearchClient searchClient;
    private final PageFetcher pageFetcher;
    private final SourceRegistry sourceRegistry;
    private final int maxSearches;
    private final int maxFetches;
    private final AtomicInteger searchCount = new AtomicInteger();
    private final AtomicInteger fetchCount = new AtomicInteger();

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
        int current = searchCount.incrementAndGet();
        if (current > maxSearches) {
            log.info("Search tool call limit reached limit={}", maxSearches);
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
            hits.forEach(hit -> sourceRegistry.recordUrl(hit.url()));
            return hits;
        } catch (SearchException ex) {
            log.warn("searchWeb tool error: {}", ex.getMessage());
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
        int current = fetchCount.incrementAndGet();
        if (current > maxFetches) {
            log.info("Fetch tool call limit reached limit={}", maxFetches);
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
            return page;
        } catch (FetchException ex) {
            log.warn("fetchPage tool error url={}: {}", url, ex.getMessage());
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
}
