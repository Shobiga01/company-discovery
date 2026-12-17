package com.onboarding.mcp.fetch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.onboarding.mcp.exception.FetchException;
import java.net.InetAddress;
import java.net.URI;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SsrfGuardTest {

    @Test
    void allowsPublicHttpsUrl() {
        SsrfGuard guard = new SsrfGuard(host -> List.of(InetAddress.getByAddress(host, new byte[]{93, (byte) 184, (byte) 216, 34})));

        URI validated = guard.validateAndNormalize("https://c1exchange.com/about");

        assertThat(validated.getHost()).isEqualTo("c1exchange.com");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "127.0.0.1",
            "10.0.0.1",
            "172.16.5.4",
            "192.168.1.10",
            "169.254.169.254",
            "100.64.0.1",
            "0.0.0.0",
            "::1",
            "fc00::1"
    })
    void blocksNonPublicResolvedIpAddresses(String ipLiteral) {
        SsrfGuard guard = new SsrfGuard(host -> List.of(InetAddress.getByName(ipLiteral)));

        assertThatThrownBy(() -> guard.validateAndNormalize("https://target.example.com/"))
                .isInstanceOf(FetchException.class)
                .hasMessageContaining("Blocked non-public IP");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "file:///etc/passwd",
            "ftp://example.com/file",
            "https://user:pass@example.com/",
            "http://localhost/admin",
            "http://metadata.google.internal/computeMetadata/v1/",
            "https://internal.service.local/api",
            "https://example.com:8080/internal"
    })
    void blocksUnsafeSchemesCredentialsHostnamesAndPorts(String badUrl) {
        SsrfGuard guard = new SsrfGuard(host -> List.of(InetAddress.getByAddress(host, new byte[]{93, (byte) 184, (byte) 216, 34})));

        assertThatThrownBy(() -> guard.validateAndNormalize(badUrl))
                .isInstanceOf(FetchException.class);
    }
}
