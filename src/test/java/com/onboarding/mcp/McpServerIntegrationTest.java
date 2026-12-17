package com.onboarding.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.annotation.Autowired;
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

    @Autowired
    private ToolCallbackProvider toolCallbackProvider;

    @Test
    void registersSearchWebAndFetchPageToolCallbacks() {
        List<String> toolNames = Arrays.stream(toolCallbackProvider.getToolCallbacks())
                .map(cb -> cb.getToolDefinition().name())
                .toList();

        assertThat(toolNames).containsExactlyInAnyOrder("resolveWorkDomain", "searchWeb", "fetchPage");

        for (ToolCallback callback : toolCallbackProvider.getToolCallbacks()) {
            assertThat(callback.getToolDefinition().description()).isNotBlank();
            assertThat(callback.getToolDefinition().inputSchema()).isNotBlank();
        }
    }

    @Test
    void mcpStreamableEndpointInitializesAndListsTools() {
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

        var notifySpec = client.post()
                .uri("/mcp")
                .contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.ACCEPT, "application/json, text/event-stream");
        if (sessionId != null && !sessionId.isBlank()) {
            notifySpec = notifySpec.header("Mcp-Session-Id", sessionId);
        }
        notifySpec.body(Map.of("jsonrpc", "2.0", "method", "notifications/initialized"))
                .retrieve()
                .toBodilessEntity();

        var listRequestSpec = client.post()
                .uri("/mcp")
                .contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.ACCEPT, "application/json, text/event-stream");
        if (sessionId != null && !sessionId.isBlank()) {
            listRequestSpec = listRequestSpec.header("Mcp-Session-Id", sessionId);
        }

        ResponseEntity<String> toolsResponse = listRequestSpec
                .body(Map.of("jsonrpc", "2.0", "id", 2, "method", "tools/list"))
                .retrieve()
                .toEntity(String.class);

        assertThat(toolsResponse.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(toolsResponse.getBody())
                .contains("resolveWorkDomain")
                .contains("searchWeb")
                .contains("fetchPage");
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
}
