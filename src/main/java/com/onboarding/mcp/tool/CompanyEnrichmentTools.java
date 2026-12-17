package com.onboarding.mcp.tool;

import com.onboarding.mcp.api.EnrichResponse;
import com.onboarding.mcp.exception.FreeEmailDomainException;
import com.onboarding.mcp.exception.InvalidEmailException;
import com.onboarding.mcp.exception.RateLimitExceededException;
import com.onboarding.mcp.service.EnrichmentService;
import java.util.function.Supplier;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;


@Component
public class CompanyEnrichmentTools {

    private final EnrichmentService enrichmentService;

    public CompanyEnrichmentTools(EnrichmentService enrichmentService) {
        this.enrichmentService = enrichmentService;
    }

    @McpTool(
            name = "enrichCompany",
            description = "Given a work email address, returns the company's profile (name, description, industry, "
                    + "HQ, operating regions, size, business model) and its products/services with supporting source URLs. "
                    + "Takes 10-30 seconds on cache miss. Personal emails like gmail.com are rejected."
    )
    public EnrichToolResult enrichCompany(
            @McpToolParam(description = "Work email address, e.g. 'jane@c1exchange.com'")
            String email
    ) {
        return executeSafely(() -> enrichmentService.enrich(email));
    }

    @McpTool(
            name = "enrichCompanyByDomain",
            description = "Given a corporate domain (e.g. 'c1exchange.com'), returns the company's profile and "
                    + "products/services with supporting source URLs. Takes 10-30 seconds on cache miss. "
                    + "Personal or disposable domains like gmail.com are rejected."
    )
    public EnrichToolResult enrichCompanyByDomain(
            @McpToolParam(description = "Corporate domain name, e.g. 'c1exchange.com'")
            String domain
    ) {
        return executeSafely(() -> enrichmentService.enrichByDomain(domain));
    }

    private EnrichToolResult executeSafely(Supplier<EnrichResponse> action) {
        try {
            return EnrichToolResult.ok(action.get());
        } catch (InvalidEmailException ex) {
            return EnrichToolResult.error("INVALID_EMAIL", ex.getMessage());
        } catch (FreeEmailDomainException ex) {
            return EnrichToolResult.error("WORK_EMAIL_REQUIRED", ex.getMessage());
        } catch (RateLimitExceededException ex) {
            return EnrichToolResult.error("RATE_LIMITED", ex.getMessage());
        }
    }

   
    public record EnrichToolResult(
            boolean success,
            String errorCode,
            String errorMessage,
            EnrichResponse data
    ) {
        public static EnrichToolResult ok(EnrichResponse response) {
            return new EnrichToolResult(true, null, null, response);
        }

        public static EnrichToolResult error(String code, String message) {
            return new EnrichToolResult(false, code, message, null);
        }
    }
}
