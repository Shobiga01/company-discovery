package com.onboarding.mcp.research;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Live Gemini connectivity smoke test. Runs automatically when GEMINI_API_KEY is set.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "GEMINI_API_KEY", matches = "^(?!not-configured$).*\\S.*")
class GeminiLiveSmokeTest {

    @Autowired
    private ChatClient chatClient;

    @Test
    void geminiChatClientResponds() {
        String reply = chatClient.prompt()
                .user("Reply with the single word OK.")
                .call()
                .content();

        assertThat(reply).isNotBlank().containsIgnoringCase("OK");
    }
}
