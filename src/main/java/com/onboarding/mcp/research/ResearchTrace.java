package com.onboarding.mcp.research;

import com.onboarding.mcp.model.EnrichmentResult;
import java.time.Instant;
import java.util.List;

/**
 * Captures the end-to-end LLM prompts, tool-calling steps, raw output, and validated result
 * for a single domain research run so developers can inspect the flow in the test UI.
 */
public record ResearchTrace(
        String domain,
        Instant timestamp,
        long latencyMs,
        String systemPrompt,
        String userPrompt,
        List<ToolCallTrace> toolCalls,
        List<String> verifiedUrls,
        String rawLlmOutput,
        String repairPrompt,
        String repairedRawOutput,
        EnrichmentResult validatedResult
) {
    public record ToolCallTrace(
            int sequence,
            String toolName,
            String arguments,
            long latencyMs,
            String resultSummary,
            List<String> urlsRecorded
    ) {
    }
}
