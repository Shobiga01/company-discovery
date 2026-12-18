package com.onboarding.mcp.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.onboarding.mcp.config.AiConfig.EnrichmentPromptResources;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("gcs")
class ActuatorRefreshIntegrationTest {

    private static final Map<String, String> OBJECTS = new ConcurrentHashMap<>(Map.of(
            "enrichment/system.v1.st", "System initial prompt",
            "enrichment/user.v1.st", "User initial prompt for {domain}"
    ));

    private static HttpServer stubGcsServer;

    @LocalServerPort
    private int port;

    @Autowired
    private EnrichmentPromptResources prompts;

    @DynamicPropertySource
    static void registerGcsEndpoint(DynamicPropertyRegistry registry) throws IOException {
        stubGcsServer = GcsPromptResolutionTest.startStubGcsServer(OBJECTS);
        registry.add("app.prompts.gcs-endpoint", () -> "http://localhost:" + stubGcsServer.getAddress().getPort());
    }

    @AfterAll
    static void stopServer() {
        if (stubGcsServer != null) {
            stubGcsServer.stop(0);
        }
    }

    @Test
    void actuatorRefreshReloadsPromptsFromGcsWithoutRestart() {
        assertThat(prompts.system()).isEqualTo("System initial prompt");
        assertThat(prompts.user()).isEqualTo("User initial prompt for {domain}");

        OBJECTS.put("enrichment/system.v1.st", "System updated prompt");
        OBJECTS.put("enrichment/user.v1.st", "User updated prompt for {domain}");

        assertThat(prompts.system()).isEqualTo("System initial prompt");

        RestClient client = RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .build();

        ResponseEntity<String> refreshResponse = client.post()
                .uri("/actuator/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .retrieve()
                .toEntity(String.class);

        assertThat(refreshResponse.getStatusCode().value()).isEqualTo(200);
        assertThat(prompts.system()).isEqualTo("System updated prompt");
        assertThat(prompts.user()).isEqualTo("User updated prompt for {domain}");
    }
}
