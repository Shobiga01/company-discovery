package com.onboarding.mcp.fetch;

import com.onboarding.mcp.exception.FetchException;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Validates target URLs and resolved IP addresses to prevent Server-Side Request Forgery (SSRF).
 */
@Component
public class SsrfGuard {

    private static final Set<Integer> ALLOWED_PORTS = Set.of(-1, 80, 443);
    private static final Set<String> BLOCKED_HOSTNAMES = Set.of(
            "localhost",
            "metadata.google.internal",
            "metadata.goog"
    );

    @FunctionalInterface
    public interface DnsResolver {
        List<InetAddress> resolveAll(String host) throws UnknownHostException;
    }

    private final DnsResolver dnsResolver;

    @Autowired
    public SsrfGuard() {
        this(host -> List.of(InetAddress.getAllByName(host)));
    }

    SsrfGuard(DnsResolver dnsResolver) {
        this.dnsResolver = dnsResolver;
    }

    /**
     * Validates scheme, hostname, port, and every DNS-resolved IP address for {@code rawUrl}.
     */
    public URI validateAndNormalize(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new FetchException("URL must not be blank");
        }

        URI uri;
        try {
            uri = URI.create(rawUrl.trim());
        } catch (IllegalArgumentException ex) {
            throw new FetchException("Invalid URL syntax: " + rawUrl, ex);
        }

        String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.ROOT) : "";
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new FetchException("Only http and https URLs are allowed");
        }

        if (uri.getRawUserInfo() != null) {
            throw new FetchException("URLs with embedded credentials are not allowed");
        }

        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new FetchException("URL must contain a valid host");
        }

        String normalizedHost = host.toLowerCase(Locale.ROOT);
        if (isBlockedHostname(normalizedHost)) {
            throw new FetchException("Blocked internal hostname: " + normalizedHost);
        }

        if (!ALLOWED_PORTS.contains(uri.getPort())) {
            throw new FetchException("Port is not allowed: " + uri.getPort());
        }

        List<InetAddress> addresses;
        try {
            addresses = dnsResolver.resolveAll(normalizedHost);
        } catch (UnknownHostException ex) {
            throw new FetchException("Could not resolve host: " + normalizedHost, ex);
        }

        if (addresses == null || addresses.isEmpty()) {
            throw new FetchException("No IP addresses resolved for host: " + normalizedHost);
        }

        for (InetAddress address : addresses) {
            if (isDisallowedAddress(address)) {
                throw new FetchException("Blocked non-public IP address for host: " + normalizedHost);
            }
        }

        return uri;
    }

    private boolean isBlockedHostname(String host) {
        return BLOCKED_HOSTNAMES.contains(host)
                || host.endsWith(".localhost")
                || host.endsWith(".local")
                || host.endsWith(".internal");
    }

    private boolean isDisallowedAddress(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (bytes.length == 4) {
            int first = Byte.toUnsignedInt(bytes[0]);
            int second = Byte.toUnsignedInt(bytes[1]);
            // Carrier-grade NAT 100.64.0.0/10 or "this network" 0.0.0.0/8
            return first == 0 || (first == 100 && (second & 0xC0) == 64);
        }
        if (bytes.length == 16) {
            int first = Byte.toUnsignedInt(bytes[0]);
            // IPv6 Unique Local Address fc00::/7
            return (first & 0xFE) == 0xFC;
        }
        return false;
    }
}
