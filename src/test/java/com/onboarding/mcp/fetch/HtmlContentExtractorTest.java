package com.onboarding.mcp.fetch;

import static org.assertj.core.api.Assertions.assertThat;

import com.onboarding.mcp.model.InternalLink;
import com.onboarding.mcp.model.PageContent;
import org.junit.jupiter.api.Test;

class HtmlContentExtractorTest {

    @Test
    void extractsJsonLdMetadataCleanedTextAndRankedInternalLinks() {
        HtmlContentExtractor extractor = new HtmlContentExtractor(500, 5);
        String html = """
                <html>
                  <head>
                    <title>  C1X | AdTech Platform  </title>
                    <meta name="description" content="Enterprise marketing technology company.">
                    <script type="application/ld+json">
                      {"@context":"https://schema.org","@type":"Organization","name":"C1X, Inc."}
                    </script>
                    <script>window.evil = "ignore me";</script>
                  </head>
                  <body>
                    <nav>
                      <a href="/blog/news">Blog</a>
                      <a href="/products">Products</a>
                      <a href="/about">About Us</a>
                      <a href="https://twitter.com/c1x">Twitter</a>
                      <a href="/brochure.pdf">Brochure</a>
                    </nav>
                    <main>
                      <h1>C1X builds AI marketing tools.</h1>
                      <p>Our platform automates programmatic media buying for global brands and agencies.</p>
                    </main>
                    <footer>Copyright 2026</footer>
                  </body>
                </html>
                """;

        PageContent page = extractor.extract("https://c1exchange.com", "https://c1exchange.com/", 200, html);

        assertThat(page.title()).isEqualTo("C1X | AdTech Platform");
        assertThat(page.metaDescription()).isEqualTo("Enterprise marketing technology company.");
        assertThat(page.jsonLdBlocks()).hasSize(1);
        assertThat(page.jsonLdBlocks().getFirst()).contains("C1X, Inc.");
        assertThat(page.content())
                .contains("C1X builds AI marketing tools.")
                .doesNotContain("ignore me")
                .doesNotContain("Copyright 2026");

        assertThat(page.internalLinks())
                .extracting(InternalLink::url)
                .contains("https://c1exchange.com/products", "https://c1exchange.com/about", "https://c1exchange.com/blog/news")
                .doesNotContain("https://twitter.com/c1x", "https://c1exchange.com/brochure.pdf");
        assertThat(page.internalLinks().getFirst().url()).isEqualTo("https://c1exchange.com/products");
    }
}
