package com.onboarding.mcp.tool;

import com.onboarding.mcp.exception.FreeEmailDomainException;
import com.onboarding.mcp.exception.InvalidEmailException;
import com.onboarding.mcp.fetch.PageFetcher;
import com.onboarding.mcp.model.DomainResolutionResult;
import com.onboarding.mcp.model.PageContent;
import com.onboarding.mcp.model.SearchHit;
import com.onboarding.mcp.search.SearchClient;
import com.onboarding.mcp.service.DomainResolver;
import java.net.URI;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/**
 * Exposes company-discovery capabilities as Spring AI / MCP tools.
 */
@Component
public class CompanyDiscoveryTools {

    private static final Logger log = LoggerFactory.getLogger(CompanyDiscoveryTools.class);

    private final DomainResolver domainResolver;
    private final SearchClient searchClient;
    private final PageFetcher pageFetcher;

    public CompanyDiscoveryTools(
            DomainResolver domainResolver,
            SearchClient searchClient,
            PageFetcher pageFetcher
    ) {
        this.domainResolver = domainResolver;
        this.searchClient = searchClient;
        this.pageFetcher = pageFetcher;
    }

    @Tool(
            name = "resolveWorkDomain",
            description = "Extract and normalize the corporate domain from an email address, and reject "
                    + "personal or temporary email domains such as gmail.com."
    )
    public DomainResolutionResult resolveWorkDomain(
            @ToolParam(description = "Work email address, e.g. 'jane@c1exchange.com'")
            String email
    ) {
        try {
            String domain = domainResolver.resolveWorkDomain(email);
            log.info("MCP tool resolveWorkDomain email={} domain={}", domainResolver.maskEmail(email), domain);
            return new DomainResolutionResult(domain, true, true, "Corporate domain resolved.");
        } catch (FreeEmailDomainException ex) {
            return new DomainResolutionResult(ex.getDomain(), true, false, ex.getMessage());
        } catch (InvalidEmailException ex) {
            return new DomainResolutionResult(null, false, false, ex.getMessage());
        }
    }

    @Tool(
            name = "searchWeb",
            description = "Search the public web for company details, products, services, headquarters, "
                    + "headcount, and operating regions. Returns normalized search results with title, url, and snippet."
    )
    public List<SearchHit> searchWeb(
            @ToolParam(description = "Search query, e.g. 'c1exchange.com products and services'")
            String query,
            @ToolParam(description = "Optional maximum results between 1 and 10; defaults to 5", required = false)
            Integer maxResults
    ) {
        long startNanos = System.nanoTime();
        List<SearchHit> hits = maxResults != null
                ? searchClient.search(query, maxResults)
                : searchClient.search(query);
        long latencyMs = (System.nanoTime() - startNanos) / 1_000_000;
        log.info("MCP tool searchWeb hits={} latencyMs={}", hits.size(), latencyMs);
        return hits;
    }

    @Tool(
            name = "fetchPage",
            description = "Safely fetch a public http/https web page and return its title, meta description, "
                    + "JSON-LD blocks, cleaned text content, and ranked internal links (such as /about, /products, /services)."
    )
    public PageContent fetchPage(
            @ToolParam(description = "Full public http or https URL to fetch")
            String url
    ) {
        long startNanos = System.nanoTime();
        PageContent page = pageFetcher.fetch(url);
        long latencyMs = (System.nanoTime() - startNanos) / 1_000_000;
        log.info("MCP tool fetchPage host={} status={} contentChars={} internalLinks={} latencyMs={}",
                safeHost(page.finalUrl()), page.statusCode(),
                page.content().length(), page.internalLinks().size(), latencyMs);
        return page;
    }

    private String safeHost(String url) {
        try {
            String host = URI.create(url).getHost();
            return host != null ? host : "unknown";
        } catch (IllegalArgumentException ex) {
            return "unknown";
        }
    }
}
