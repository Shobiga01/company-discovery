package com.onboarding.mcp.research;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.onboarding.mcp.exception.FetchException;
import com.onboarding.mcp.fetch.PageFetcher;
import com.onboarding.mcp.model.PageContent;
import com.onboarding.mcp.model.SearchHit;
import com.onboarding.mcp.search.SearchClient;
import java.util.List;
import org.junit.jupiter.api.Test;

class ResearchToolSessionTest {

    @Test
    void enforcesSearchAndFetchCapsAndRecordsObservedUrls() {
        SearchClient searchClient = mock(SearchClient.class);
        PageFetcher pageFetcher = mock(PageFetcher.class);
        SourceRegistry registry = new SourceRegistry();

        when(searchClient.search("c1x"))
                .thenReturn(List.of(new SearchHit("C1X", "https://c1exchange.com/about", "About C1X")));
        when(pageFetcher.fetch("https://c1exchange.com"))
                .thenReturn(new PageContent(
                        "https://c1exchange.com",
                        "https://www.c1exchange.com/",
                        200, "C1X", "AdTech", List.of(), "Company overview", List.of()
                ));

        ResearchToolSession session = new ResearchToolSession(searchClient, pageFetcher, registry, 1, 1);

        List<SearchHit> firstSearch = session.searchWeb("c1x", null);
        List<SearchHit> secondSearch = session.searchWeb("c1x", null);

        PageContent firstFetch = session.fetchPage("https://c1exchange.com");
        PageContent secondFetch = session.fetchPage("https://c1exchange.com/products");

        assertThat(firstSearch).hasSize(1);
        assertThat(secondSearch.getFirst().title()).isEqualTo("Search limit reached");
        assertThat(firstFetch.statusCode()).isEqualTo(200);
        assertThat(secondFetch.statusCode()).isZero();
        assertThat(secondFetch.content()).contains("Fetch tool limit reached");

        assertThat(registry.isVerified("https://c1exchange.com/about")).isTrue();
        assertThat(registry.isVerified("https://c1exchange.com/")).isTrue();
        assertThat(session.searchCallsUsed()).isEqualTo(1);
        assertThat(session.fetchCallsUsed()).isEqualTo(1);
        verify(searchClient, times(1)).search("c1x");
        verify(pageFetcher, times(1)).fetch("https://c1exchange.com");
    }

    @Test
    void handlesFetchExceptionSoftlyInsideToolLoop() {
        SearchClient searchClient = mock(SearchClient.class);
        PageFetcher pageFetcher = mock(PageFetcher.class);
        SourceRegistry registry = new SourceRegistry();

        when(pageFetcher.fetch("http://127.0.0.1/secret"))
                .thenThrow(new FetchException("Blocked non-public IP"));

        ResearchToolSession session = new ResearchToolSession(searchClient, pageFetcher, registry, 2, 2);
        PageContent result = session.fetchPage("http://127.0.0.1/secret");

        assertThat(result.statusCode()).isZero();
        assertThat(result.content()).contains("FETCH_ERROR");
        assertThat(registry.recordedUrls()).isEmpty();
    }
}
