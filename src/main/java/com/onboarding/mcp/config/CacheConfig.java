package com.onboarding.mcp.config;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.onboarding.mcp.model.EnrichmentResult;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configures the domain-keyed enrichment cache.
 */
@Configuration
public class CacheConfig {

    @Bean
    public Cache<String, EnrichmentResult> enrichmentCache(McpToolsProperties properties) {
        return Caffeine.newBuilder()
                .expireAfterWrite(properties.cache().ttl())
                .maximumSize(properties.cache().maxSize())
                .build();
    }
}
