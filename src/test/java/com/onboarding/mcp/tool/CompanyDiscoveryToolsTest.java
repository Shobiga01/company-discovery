package com.onboarding.mcp.tool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.onboarding.mcp.fetch.PageFetcher;
import com.onboarding.mcp.model.DomainResolutionResult;
import com.onboarding.mcp.model.InternalLink;
import com.onboarding.mcp.model.PageContent;
import com.onboarding.mcp.model.SearchHit;
import com.onboarding.mcp.search.SearchClient;
import com.onboarding.mcp.service.DomainResolver;
import java.util.List;
import org.junit.jupiter.api.Test;

class CompanyDiscoveryToolsTest {

    private final DomainResolver domainResolver = new DomainResolver();

    @Test
    void resolvesWorkDomainAndRejectsPersonalOrInvalidEmails() {
        CompanyDiscoveryTools tools = new CompanyDiscoveryTools(
                domainResolver, mock(SearchClient.class), mock(PageFetcher.class));

        DomainResolutionResult valid = tools.resolveWorkDomain("jane@C1Exchange.com");
        DomainResolutionResult free = tools.resolveWorkDomain("jane@gmail.com");
        DomainResolutionResult invalid = tools.resolveWorkDomain("not-an-email");

        assertThat(valid.valid()).isTrue();
        assertThat(valid.workEmail()).isTrue();
        assertThat(valid.domain()).isEqualTo("c1exchange.com");

        assertThat(free.valid()).isTrue();
        assertThat(free.workEmail()).isFalse();
        assertThat(free.domain()).isEqualTo("gmail.com");
        assertThat(free.message()).contains("Work email required");

        assertThat(invalid.valid()).isFalse();
        assertThat(invalid.workEmail()).isFalse();
        assertThat(invalid.domain()).isNull();
    }

    @Test
    void delegatesSearchWebWithDefaultAndExplicitMaxResults() {
        SearchClient searchClient = mock(SearchClient.class);
        PageFetcher pageFetcher = mock(PageFetcher.class);
        List<SearchHit> expected = List.of(new SearchHit("C1X", "https://c1exchange.com/", "AdTech platform"));
        when(searchClient.search("c1exchange.com")).thenReturn(expected);
        when(searchClient.search("c1exchange.com", 3)).thenReturn(expected);

        CompanyDiscoveryTools tools = new CompanyDiscoveryTools(domainResolver, searchClient, pageFetcher);

        assertThat(tools.searchWeb("c1exchange.com", null)).isEqualTo(expected);
        assertThat(tools.searchWeb("c1exchange.com", 3)).isEqualTo(expected);
        verify(searchClient).search("c1exchange.com");
        verify(searchClient).search("c1exchange.com", 3);
    }

    @Test
    void delegatesFetchPage() {
        SearchClient searchClient = mock(SearchClient.class);
        PageFetcher pageFetcher = mock(PageFetcher.class);
        PageContent expected = new PageContent(
                "https://c1exchange.com",
                "https://c1exchange.com/",
                200,
                "C1X",
                "AdTech",
                List.of(),
                "C1X builds marketing technology products.",
                List.of(new InternalLink("Products", "https://c1exchange.com/products"))
        );
        when(pageFetcher.fetch("https://c1exchange.com")).thenReturn(expected);

        CompanyDiscoveryTools tools = new CompanyDiscoveryTools(domainResolver, searchClient, pageFetcher);
        PageContent actual = tools.fetchPage("https://c1exchange.com");

        assertThat(actual).isEqualTo(expected);
        verify(pageFetcher).fetch("https://c1exchange.com");
    }
}
