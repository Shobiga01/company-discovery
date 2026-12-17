package com.onboarding.mcp.api;

import com.onboarding.mcp.service.EnrichmentService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoint invoked by the onboarding chat/UI when a user submits a work email.
 */
@RestController
@RequestMapping("/api/enrich")
public class EnrichmentController {

    private final EnrichmentService enrichmentService;

    public EnrichmentController(EnrichmentService enrichmentService) {
        this.enrichmentService = enrichmentService;
    }

    @PostMapping
    public EnrichResponse enrich(@Valid @RequestBody EnrichRequest request) {
        return enrichmentService.enrich(request.email());
    }
}
