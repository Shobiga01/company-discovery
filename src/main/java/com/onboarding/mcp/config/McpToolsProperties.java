package com.onboarding.mcp.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Strongly typed, startup-validated configuration properties under {@code app.*}.
 */
@Validated
@ConfigurationProperties(prefix = "app")
public record McpToolsProperties(
        @Valid @NotNull Prompts prompts,
        @Valid @NotNull Limits limits,
        @Valid @NotNull Cache cache,
        @Valid @NotNull Search search,
        @Valid @NotNull Fetch fetch
) {

    public record Prompts(
            @NotBlank String location,
            @NotBlank String version
    ) {
    }

    public record Limits(
            @Positive int maxSearches,
            @Positive int maxFetches,
            @NotNull Duration requestTimeout
    ) {
    }

    public record Cache(
            @NotNull Duration ttl,
            @Positive long maxSize
    ) {
    }

    public record Search(@Valid @NotNull Tavily tavily) {
    }

    public record Tavily(
            @NotBlank String baseUrl,
            @NotBlank String apiKey,
            @Positive int maxResults,
            @NotBlank String searchDepth,
            @NotNull Duration timeout
    ) {
    }

    public record Fetch(
            @NotNull Duration connectTimeout,
            @NotNull Duration readTimeout,
            @Positive int maxBytes,
            @PositiveOrZero int maxRedirects,
            @Positive int maxContentChars,
            @Positive int maxInternalLinks,
            @NotBlank String userAgent
    ) {
    }
}
