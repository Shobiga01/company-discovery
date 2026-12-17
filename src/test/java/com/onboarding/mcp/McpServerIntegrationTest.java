package com.onboarding.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class McpServerIntegrationTest {

    @LocalServerPort
    private int port;

    @Test
    void mcpStreamableEndpointExposesEnrichmentToolsAndHandlesErrorsCleanly() {
        RestClient client = RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .build();

        Map<String, Object> initRequest = Map.of(
                "jsonrpc", "2.0",
                "id", 1,
                "method", "initialize",
                "params", Map.of(
                        "protocolVersion", "2025-03-26",
                        "capabilities", Map.of(),
                        "clientInfo", Map.of("name", "test-client", "version", "1.0.0")
                )
        );

        ResponseEntity<String> initResponse = client.post()
                .uri("/mcp")
                .contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.ACCEPT, "application/json, text/event-stream")
                .body(initRequest)
                .retrieve()
                .toEntity(String.class);

        assertThat(initResponse.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(initResponse.getBody()).contains("onboarding-mcp");

        String sessionId = initResponse.getHeaders().getFirst("Mcp-Session-Id");

        mcpPost(client, sessionId, Map.of("jsonrpc", "2.0", "method", "notifications/initialized"));

        ResponseEntity<String> toolsResponse = mcpPost(
                client,
                sessionId,
                Map.of("jsonrpc", "2.0", "id", 2, "method", "tools/list")
        );

        assertThat(toolsResponse.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(toolsResponse.getBody())
                .contains("enrichCompany")
                .contains("enrichCompanyByDomain")
                .doesNotContain("searchWeb")
                .doesNotContain("fetchPage")
                .doesNotContain("resolveWorkDomain");

        ResponseEntity<String> callResponse = mcpPost(
                client,
                sessionId,
                Map.of(
                        "jsonrpc", "2.0",
                        "id", 3,
                        "method", "tools/call",
                        "params", Map.of(
                                "name", "enrichCompany",
                                "arguments", Map.of("email", "jane@gmail.com")
                        )
                )
        );

        assertThat(callResponse.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(callResponse.getBody())
                .contains("WORK_EMAIL_REQUIRED")
                .contains("gmail.com");
    }

    @Test
    void servesStaticChatInterface() {
        RestClient client = RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .build();

        ResponseEntity<String> html = client.get()
                .uri("/")
                .retrieve()
                .toEntity(String.class);

        assertThat(html.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(html.getBody())
                .contains("Company Discovery Chat")
                .contains("app.js");

        ResponseEntity<String> js = client.get()
                .uri("/app.js")
                .retrieve()
                .toEntity(String.class);
        assertThat(js.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(js.getBody()).contains("/api/enrich");

        ResponseEntity<String> css = client.get()
                .uri("/styles.css")
                .retrieve()
                .toEntity(String.class);
        assertThat(css.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(css.getBody()).contains(".chat-messages");
    }

    private ResponseEntity<String> mcpPost(RestClient client, String sessionId, Map<String, Object> body) {
        var spec = client.post()
                .uri("/mcp")
                .contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.ACCEPT, "application/json, text/event-stream");
        if (sessionId != null && !sessionId.isBlank()) {
            spec = spec.header("Mcp-Session-Id", sessionId);
        }
        return spec.body(body).retrieve().toEntity(String.class);
    }
}
