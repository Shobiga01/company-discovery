package com.onboarding.mcp.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.api.gax.core.CredentialsProvider;
import com.google.cloud.NoCredentials;
import com.google.cloud.spring.autoconfigure.core.GcpContextAutoConfiguration;
import com.google.cloud.spring.autoconfigure.storage.GcpStorageAutoConfiguration;
import com.google.cloud.storage.Storage;
import com.onboarding.mcp.config.AiConfig.EnrichmentPromptResources;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cloud.autoconfigure.RefreshAutoConfiguration;
import org.springframework.cloud.context.config.annotation.RefreshScope;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;

class GcsPromptResolutionTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    RefreshAutoConfiguration.class,
                    GcpContextAutoConfiguration.class,
                    GcpStorageAutoConfiguration.class
            ))
            .withUserConfiguration(GcsStorageConfig.class, PromptBindingConfig.class);

    @Test
    void loadsGsPromptsAndReloadsOnRefreshScopeRefresh() throws Exception {
        Map<String, String> objects = new ConcurrentHashMap<>(Map.of(
                "enrichment/system.v1.st", "System prompt from GCS v1",
                "enrichment/user.v1.st", "User prompt for {domain} v1"
        ));

        HttpServer server = startStubGcsServer(objects);
        try {
            String endpoint = "http://localhost:" + server.getAddress().getPort();
            contextRunner
                    .withPropertyValues(
                            "spring.cloud.gcp.core.enabled=true",
                            "spring.cloud.gcp.storage.enabled=true",
                            "spring.cloud.gcp.project-id=local-dev",
                            "app.prompts.location=gs://onboarding-prompts/",
                            "app.prompts.version=v1",
                            "app.prompts.gcs-endpoint=" + endpoint
                    )
                    .run(context -> {
                        assertThat(context).hasSingleBean(Storage.class);
                        assertThat(context).hasSingleBean(CredentialsProvider.class);
                        assertThat(context.getBean(CredentialsProvider.class).getCredentials())
                                .isSameAs(NoCredentials.getInstance());

                        EnrichmentPromptResources prompts = context.getBean(EnrichmentPromptResources.class);
                        assertThat(prompts.system()).isEqualTo("System prompt from GCS v1");
                        assertThat(prompts.user()).isEqualTo("User prompt for {domain} v1");

                        objects.put("enrichment/system.v1.st", "System prompt from GCS v2");
                        objects.put("enrichment/user.v1.st", "User prompt for {domain} v2");

                        // Cached in memory until RefreshScope is refreshed
                        assertThat(prompts.system()).isEqualTo("System prompt from GCS v1");

                        context.getBean(org.springframework.cloud.context.scope.refresh.RefreshScope.class).refreshAll();

                        assertThat(prompts.system()).isEqualTo("System prompt from GCS v2");
                        assertThat(prompts.user()).isEqualTo("User prompt for {domain} v2");
                    });
        } finally {
            server.stop(0);
        }
    }

    @Test
    void disablesEmulatorBeansWhenGcsEndpointIsBlank() {
        new ApplicationContextRunner()
                .withUserConfiguration(GcsStorageConfig.class)
                .withPropertyValues("app.prompts.gcs-endpoint=")
                .run(context -> {
                    assertThat(context).doesNotHaveBean(GcsStorageConfig.class);
                    assertThat(context).doesNotHaveBean(Storage.class);
                    assertThat(context).doesNotHaveBean(CredentialsProvider.class);
                });
    }

    static HttpServer startStubGcsServer(Map<String, String> objectsByName) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/storage/v1/b/onboarding-prompts/o/", exchange -> {
            String rawPath = exchange.getRequestURI().getPath();
            String encodedName = rawPath.substring("/storage/v1/b/onboarding-prompts/o/".length());
            String objectName = URLDecoder.decode(encodedName, StandardCharsets.UTF_8);
            String body = objectsByName.get(objectName);
            if (body == null) {
                exchange.sendResponseHeaders(404, -1);
                exchange.close();
                return;
            }
            byte[] bytes;
            if ("alt=media".equals(exchange.getRequestURI().getQuery())) {
                bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "text/plain");
            } else {
                String json = """
                        {"kind":"storage#object","bucket":"onboarding-prompts","name":"%s","size":"%d"}
                        """.formatted(objectName, body.getBytes(StandardCharsets.UTF_8).length);
                bytes = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
            }
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.createContext("/download/storage/v1/b/onboarding-prompts/o/", exchange -> {
            String rawPath = exchange.getRequestURI().getPath();
            String encodedName = rawPath.substring("/download/storage/v1/b/onboarding-prompts/o/".length());
            String objectName = URLDecoder.decode(encodedName, StandardCharsets.UTF_8);
            String body = objectsByName.get(objectName);
            if (body == null) {
                exchange.sendResponseHeaders(404, -1);
                exchange.close();
                return;
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/plain");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        return server;
    }

    @Configuration(proxyBeanMethods = false)
    static class PromptBindingConfig {

        @Bean
        @RefreshScope
        EnrichmentPromptResources enrichmentPrompts(
                @Value("${app.prompts.location}enrichment/system.${app.prompts.version}.st") Resource systemPrompt,
                @Value("${app.prompts.location}enrichment/user.${app.prompts.version}.st") Resource userPrompt
        ) {
            try {
                return new EnrichmentPromptResources(
                        systemPrompt.getContentAsString(StandardCharsets.UTF_8),
                        userPrompt.getContentAsString(StandardCharsets.UTF_8)
                );
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        }
    }
}
