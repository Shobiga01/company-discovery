package com.onboarding.mcp.fetch;

import com.onboarding.mcp.config.McpToolsProperties;
import com.onboarding.mcp.exception.FetchException;
import com.onboarding.mcp.model.PageContent;
import com.onboarding.mcp.search.RenderedPageExtractor;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Fetches public web pages safely with hop-by-hop SSRF checks, bounded streaming,
 * Jsoup HTML/JSON-LD extraction, and optional SPA rendering fallback.
 */
@Component
public class PageFetcher {

    private static final Logger log = LoggerFactory.getLogger(PageFetcher.class);
    private static final int SPA_TEXT_THRESHOLD = 200;
    private static final Set<Integer> REDIRECT_STATUSES = Set.of(301, 302, 303, 307, 308);

    @FunctionalInterface
    interface HttpTransport {
        HttpResponse<InputStream> send(HttpRequest request) throws IOException, InterruptedException;
    }

    private final SsrfGuard ssrfGuard;
    private final HtmlContentExtractor htmlExtractor;
    private final RenderedPageExtractor renderedPageExtractor;
    private final HttpTransport transport;
    private final Duration readTimeout;
    private final int maxBytes;
    private final int maxRedirects;
    private final int maxContentChars;
    private final String userAgent;

    @Autowired
    public PageFetcher(
            SsrfGuard ssrfGuard,
            HtmlContentExtractor htmlExtractor,
            RenderedPageExtractor renderedPageExtractor,
            McpToolsProperties properties
    ) {
        this(
                ssrfGuard,
                htmlExtractor,
                renderedPageExtractor,
                createDefaultTransport(properties.fetch().connectTimeout()),
                properties.fetch().readTimeout(),
                properties.fetch().maxBytes(),
                properties.fetch().maxRedirects(),
                properties.fetch().maxContentChars(),
                properties.fetch().userAgent()
        );
    }

    PageFetcher(
            SsrfGuard ssrfGuard,
            HtmlContentExtractor htmlExtractor,
            RenderedPageExtractor renderedPageExtractor,
            HttpTransport transport,
            Duration readTimeout,
            int maxBytes,
            int maxRedirects,
            int maxContentChars,
            String userAgent
    ) {
        this.ssrfGuard = ssrfGuard;
        this.htmlExtractor = htmlExtractor;
        this.renderedPageExtractor = renderedPageExtractor;
        this.transport = transport;
        this.readTimeout = readTimeout;
        this.maxBytes = maxBytes;
        this.maxRedirects = maxRedirects;
        this.maxContentChars = maxContentChars;
        this.userAgent = userAgent;
    }

    /**
     * Validates and fetches {@code url}, following safe redirects and returning cleaned {@link PageContent}.
     */
    public PageContent fetch(String url) {
        URI currentUri = ssrfGuard.validateAndNormalize(url);

        for (int hop = 0; hop <= maxRedirects; hop++) {
            HttpRequest request = HttpRequest.newBuilder(currentUri)
                    .GET()
                    .timeout(readTimeout)
                    .header("User-Agent", userAgent)
                    .header("Accept", "text/html,application/xhtml+xml,text/plain;q=0.9")
                    .build();

            HttpResponse<InputStream> response;
            try {
                response = transport.send(request);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new FetchException("Page fetch interrupted for URL: " + currentUri, ex);
            } catch (IOException ex) {
                throw new FetchException("Failed to fetch URL: " + currentUri, ex);
            }

            int status = response.statusCode();
            if (REDIRECT_STATUSES.contains(status)) {
                closeQuietly(response.body());
                if (hop == maxRedirects) {
                    throw new FetchException("Exceeded maximum redirects (" + maxRedirects + ") for URL: " + url);
                }
                String location = response.headers().firstValue("Location")
                        .orElseThrow(() -> new FetchException("Redirect response missing Location header"));
                URI nextUri = currentUri.resolve(location.trim());
                currentUri = ssrfGuard.validateAndNormalize(nextUri.toString());
                continue;
            }

            String body = readBoundedBody(response.body(), response.headers());
            PageContent extracted = htmlExtractor.extract(url, currentUri.toString(), status, body);
            return applySpaFallbackIfNeeded(extracted, status);
        }

        throw new FetchException("Failed to resolve URL: " + url);
    }

    private PageContent applySpaFallbackIfNeeded(PageContent extracted, int status) {
        boolean looksLikeSpaShell = status >= 200 && status < 300
                && extracted.jsonLdBlocks().isEmpty()
                && extracted.content().length() < SPA_TEXT_THRESHOLD;

        if (!looksLikeSpaShell || renderedPageExtractor == null) {
            return extracted;
        }

        Optional<String> rendered = renderedPageExtractor.extractRenderedText(extracted.finalUrl());
        if (rendered.isEmpty()) {
            return extracted;
        }

        String normalized = rendered.get().trim().replaceAll("\\s+", " ");
        if (normalized.length() > maxContentChars) {
            normalized = normalized.substring(0, maxContentChars).trim();
        }
        if (normalized.length() <= extracted.content().length()) {
            return extracted;
        }

        log.debug("Applied rendered SPA fallback for url={} chars={}", extracted.finalUrl(), normalized.length());
        return new PageContent(
                extracted.requestedUrl(),
                extracted.finalUrl(),
                extracted.statusCode(),
                extracted.title(),
                extracted.metaDescription(),
                extracted.jsonLdBlocks(),
                normalized,
                extracted.internalLinks()
        );
    }

    private String readBoundedBody(InputStream stream, HttpHeaders headers) {
        if (stream == null) {
            return "";
        }
        String contentType = headers.firstValue("Content-Type")
                .map(value -> value.toLowerCase(Locale.ROOT))
                .orElse("text/html");
        if (!isSupportedTextContentType(contentType)) {
            closeQuietly(stream);
            throw new FetchException("Unsupported content type: " + contentType);
        }

        try (InputStream in = stream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int totalRead = 0;
            int read;
            while (totalRead < maxBytes && (read = in.read(buffer, 0, Math.min(buffer.length, maxBytes - totalRead))) != -1) {
                out.write(buffer, 0, read);
                totalRead += read;
            }
            return out.toString(StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new FetchException("Failed reading response body", ex);
        }
    }

    private boolean isSupportedTextContentType(String contentType) {
        return contentType.contains("text/html")
                || contentType.contains("application/xhtml+xml")
                || contentType.contains("text/plain");
    }

    private void closeQuietly(InputStream stream) {
        if (stream != null) {
            try {
                stream.close();
            } catch (IOException ignored) {
                // Best-effort close on redirect/abort.
            }
        }
    }

    private static HttpTransport createDefaultTransport(Duration connectTimeout) {
        HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(connectTimeout)
                .build();
        return request -> client.send(request, HttpResponse.BodyHandlers.ofInputStream());
    }
}
