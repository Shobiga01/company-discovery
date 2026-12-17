package com.onboarding.mcp.config;

import com.onboarding.mcp.tool.CompanyDiscoveryTools;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Registers Spring AI {@link ToolCallbackProvider} beans and local dev CORS settings.
 */
@Configuration
public class McpServerConfig {

    @Bean
    public ToolCallbackProvider companyDiscoveryToolCallbacks(CompanyDiscoveryTools tools) {
        return MethodToolCallbackProvider.builder()
                .toolObjects(tools)
                .build();
    }

    @Bean
    public WebMvcConfigurer localDevCorsConfigurer() {
        return new WebMvcConfigurer() {
            @Override
            public void addCorsMappings(CorsRegistry registry) {
                registry.addMapping("/api/**")
                        .allowedOriginPatterns("http://localhost:*", "http://127.0.0.1:*")
                        .allowedMethods("GET", "POST", "OPTIONS")
                        .allowedHeaders("*");
                registry.addMapping("/mcp")
                        .allowedOriginPatterns("http://localhost:*", "http://127.0.0.1:*")
                        .allowedMethods("GET", "POST", "DELETE", "OPTIONS")
                        .allowedHeaders("*")
                        .exposedHeaders("Mcp-Session-Id");
            }
        };
    }
}
