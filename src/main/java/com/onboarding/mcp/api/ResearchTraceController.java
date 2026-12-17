package com.onboarding.mcp.api;

import com.onboarding.mcp.research.ResearchTrace;
import com.onboarding.mcp.research.ResearchTraceStore;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes recent in-memory LLM research traces (rendered prompts, tool calls, raw output)
 * for the developer test chat UI.
 */
@RestController
@RequestMapping("/api/traces")
public class ResearchTraceController {

    private final ResearchTraceStore traceStore;

    public ResearchTraceController(ResearchTraceStore traceStore) {
        this.traceStore = traceStore;
    }

    @GetMapping("/latest")
    public ResponseEntity<ResearchTrace> latest(@RequestParam(required = false) String domain) {
        return traceStore.findByDomain(domain)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
