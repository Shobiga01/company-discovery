package com.onboarding.mcp.research;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SourceRegistryTest {

    @Test
    void normalizesTrailingSlashAndWwwWhenCheckingVerifiedUrls() {
        SourceRegistry registry = new SourceRegistry();
        registry.recordUrl("https://www.c1exchange.com/about/");

        assertThat(registry.isVerified("https://c1exchange.com/about")).isTrue();
        assertThat(registry.isVerified("https://www.c1exchange.com/about/")).isTrue();
        assertThat(registry.isVerified("https://c1exchange.com/pricing")).isFalse();
        assertThat(registry.isVerified("javascript:alert(1)")).isFalse();
    }
}
