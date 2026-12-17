package com.onboarding.mcp.research;

import java.net.URI;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-request registry of URLs genuinely returned by {@code searchWeb} or fetched via {@code fetchPage}.
 */
public class SourceRegistry {

    private final Set<String> rawUrls = ConcurrentHashMap.newKeySet();
    private final Set<String> canonicalUrls = ConcurrentHashMap.newKeySet();

    public void recordUrl(String url) {
        String canonical = canonicalize(url);
        if (canonical != null) {
            rawUrls.add(url.trim());
            canonicalUrls.add(canonical);
        }
    }

    public void recordAll(Collection<String> urls) {
        if (urls == null) {
            return;
        }
        urls.forEach(this::recordUrl);
    }

    public boolean isVerified(String candidateUrl) {
        String canonical = canonicalize(candidateUrl);
        return canonical != null && canonicalUrls.contains(canonical);
    }

    public Set<String> recordedUrls() {
        return Set.copyOf(new LinkedHashSet<>(rawUrls));
    }

    public static String canonicalize(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return null;
        }
        try {
            URI uri = URI.create(rawUrl.trim());
            String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.ROOT) : "";
            if ((!"http".equals(scheme) && !"https".equals(scheme)) || uri.getHost() == null) {
                return null;
            }
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            if (host.startsWith("www.")) {
                host = host.substring(4);
            }
            String path = uri.getRawPath();
            if (path == null || path.isEmpty() || "/".equals(path)) {
                path = "";
            } else if (path.endsWith("/")) {
                path = path.substring(0, path.length() - 1);
            }
            String query = uri.getRawQuery() != null ? "?" + uri.getRawQuery() : "";
            return scheme + "://" + host + path + query;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
