package com.onboarding.mcp.fetch;

import com.onboarding.mcp.config.McpToolsProperties;
import com.onboarding.mcp.model.InternalLink;
import com.onboarding.mcp.model.PageContent;
import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Extracts structured metadata, JSON-LD blocks, cleaned text, and high-signal same-domain links from HTML.
 */
@Component
public class HtmlContentExtractor {

    private static final int MAX_JSON_LD_BLOCKS = 5;
    private static final int MAX_JSON_LD_CHARS = 2500;
    private static final Set<String> IGNORED_EXTENSIONS = Set.of(
            ".png", ".jpg", ".jpeg", ".gif", ".svg", ".webp", ".ico",
            ".pdf", ".zip", ".css", ".js", ".xml", ".json", ".mp4", ".mp3"
    );
    private static final List<String> HIGH_SIGNAL_SEGMENTS = List.of(
            "product", "products", "platform", "solution", "solutions",
            "service", "services", "offering", "offerings", "feature", "features",
            "pricing", "about", "company", "who-we-are", "what-we-do", "contact"
    );

    private final int maxContentChars;
    private final int maxInternalLinks;

    @Autowired
    public HtmlContentExtractor(McpToolsProperties properties) {
        this(properties.fetch().maxContentChars(), properties.fetch().maxInternalLinks());
    }

    HtmlContentExtractor(int maxContentChars, int maxInternalLinks) {
        this.maxContentChars = maxContentChars;
        this.maxInternalLinks = maxInternalLinks;
    }

    /**
     * Parses HTML into a sanitized {@link PageContent} with JSON-LD, cleaned text, and ranked internal links.
     */
    public PageContent extract(String requestedUrl, String finalUrl, int statusCode, String html) {
        Document doc = Jsoup.parse(html != null ? html : "", finalUrl);

        String title = collapseWhitespace(doc.title());
        String metaDescription = extractMetaDescription(doc);
        List<String> jsonLdBlocks = extractJsonLd(doc);
        List<InternalLink> internalLinks = extractInternalLinks(doc, finalUrl);

        // Remove boilerplate and executable tags after extracting metadata and nav links.
        doc.select("script, style, noscript, svg, iframe, form, nav, footer").remove();

        String mainText = extractMainText(doc);
        return new PageContent(
                requestedUrl,
                finalUrl,
                statusCode,
                title,
                metaDescription,
                jsonLdBlocks,
                mainText,
                internalLinks
        );
    }

    private String extractMetaDescription(Document doc) {
        Element standard = doc.selectFirst("meta[name=description]");
        if (standard != null && !standard.attr("content").isBlank()) {
            return truncate(collapseWhitespace(standard.attr("content")), 400);
        }
        Element og = doc.selectFirst("meta[property=og:description]");
        if (og != null && !og.attr("content").isBlank()) {
            return truncate(collapseWhitespace(og.attr("content")), 400);
        }
        return "";
    }

    private List<String> extractJsonLd(Document doc) {
        List<String> blocks = new ArrayList<>();
        int totalChars = 0;
        for (Element script : doc.select("script[type=application/ld+json]")) {
            String raw = script.data().trim();
            if (raw.isEmpty()) {
                continue;
            }
            String compacted = raw.replaceAll("\\s+", " ");
            if (totalChars + compacted.length() > MAX_JSON_LD_CHARS) {
                int remaining = MAX_JSON_LD_CHARS - totalChars;
                if (remaining > 50) {
                    blocks.add(compacted.substring(0, remaining));
                }
                break;
            }
            blocks.add(compacted);
            totalChars += compacted.length();
            if (blocks.size() >= MAX_JSON_LD_BLOCKS) {
                break;
            }
        }
        return List.copyOf(blocks);
    }

    private List<InternalLink> extractInternalLinks(Document doc, String finalUrl) {
        URI baseUri;
        try {
            baseUri = URI.create(finalUrl);
        } catch (IllegalArgumentException ex) {
            return List.of();
        }
        String baseHost = normalizeHost(baseUri.getHost());
        if (baseHost == null) {
            return List.of();
        }

        Map<String, ScoredLink> uniqueByUrl = new LinkedHashMap<>();
        for (Element anchor : doc.select("a[href]")) {
            String absUrl = anchor.absUrl("href").trim();
            if (absUrl.isEmpty()) {
                continue;
            }
            URI targetUri;
            try {
                targetUri = URI.create(absUrl);
            } catch (IllegalArgumentException ex) {
                continue;
            }
            String scheme = targetUri.getScheme() != null ? targetUri.getScheme().toLowerCase(Locale.ROOT) : "";
            if ((!"http".equals(scheme) && !"https".equals(scheme))
                    || !baseHost.equals(normalizeHost(targetUri.getHost()))) {
                continue;
            }

            String cleanUrl = stripFragment(targetUri);
            if (cleanUrl.equals(stripFragment(baseUri)) || hasIgnoredExtension(targetUri.getPath())) {
                continue;
            }

            String label = truncate(collapseWhitespace(anchor.text()), 80);
            if (label.isEmpty()) {
                label = targetUri.getPath() != null && !targetUri.getPath().isBlank() ? targetUri.getPath() : cleanUrl;
            }

            int score = scoreLink(targetUri.getPath(), label);
            uniqueByUrl.merge(
                    cleanUrl,
                    new ScoredLink(new InternalLink(label, cleanUrl), score),
                    (a, b) -> a.score() >= b.score() ? a : b
            );
        }

        return uniqueByUrl.values().stream()
                .sorted(Comparator.comparingInt(ScoredLink::score).reversed())
                .limit(maxInternalLinks)
                .map(ScoredLink::link)
                .toList();
    }

    private String extractMainText(Document doc) {
        Element primary = doc.selectFirst("main, article, [role=main]");
        String primaryText = primary != null ? collapseWhitespace(primary.text()) : "";
        String bodyText = doc.body() != null ? collapseWhitespace(doc.body().text()) : "";
        String chosen = primaryText.length() >= 200 ? primaryText : bodyText;
        return truncate(chosen, maxContentChars);
    }

    private int scoreLink(String path, String label) {
        String combined = ((path != null ? path : "") + " " + label).toLowerCase(Locale.ROOT);
        int score = 0;
        for (int i = 0; i < HIGH_SIGNAL_SEGMENTS.size(); i++) {
            if (combined.contains(HIGH_SIGNAL_SEGMENTS.get(i))) {
                score += (HIGH_SIGNAL_SEGMENTS.size() - i) * 2;
            }
        }
        if (path != null && path.split("/").length <= 3) {
            score += 3;
        }
        return score;
    }

    private boolean hasIgnoredExtension(String path) {
        if (path == null) {
            return false;
        }
        String lower = path.toLowerCase(Locale.ROOT);
        return IGNORED_EXTENSIONS.stream().anyMatch(lower::endsWith);
    }

    private String stripFragment(URI uri) {
        String base = uri.getScheme() + "://" + uri.getAuthority()
                + (uri.getRawPath() != null ? uri.getRawPath() : "");
        if (uri.getRawQuery() != null && !uri.getRawQuery().isEmpty()) {
            base += "?" + uri.getRawQuery();
        }
        if (base.endsWith("/") && uri.getRawPath() != null && uri.getRawPath().length() > 1) {
            base = base.substring(0, base.length() - 1);
        }
        return base;
    }

    private String normalizeHost(String host) {
        if (host == null) {
            return null;
        }
        String lower = host.toLowerCase(Locale.ROOT);
        return lower.startsWith("www.") ? lower.substring(4) : lower;
    }

    private String collapseWhitespace(String text) {
        return text == null ? "" : text.trim().replaceAll("\\s+", " ");
    }

    private String truncate(String text, int maxLength) {
        if (text == null || text.length() <= maxLength) {
            return text != null ? text : "";
        }
        return text.substring(0, maxLength).trim();
    }

    private record ScoredLink(InternalLink link, int score) {
    }
}
