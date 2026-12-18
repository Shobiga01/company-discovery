package com.onboarding.mcp.tool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.onboarding.mcp.api.EnrichResponse;
import com.onboarding.mcp.api.EnrichmentMeta;
import com.onboarding.mcp.exception.FreeEmailDomainException;
import com.onboarding.mcp.exception.InvalidEmailException;
import com.onboarding.mcp.exception.RateLimitExceededException;
import com.onboarding.mcp.model.BusinessModel;
import com.onboarding.mcp.model.CompanyInfo;
import com.onboarding.mcp.model.CompanySize;
import com.onboarding.mcp.model.CompanyType;
import com.onboarding.mcp.model.Industry;
import com.onboarding.mcp.service.EnrichmentService;
import com.onboarding.mcp.tool.CompanyEnrichmentTools.EnrichToolResult;
import java.util.List;
import org.junit.jupiter.api.Test;

class CompanyEnrichmentToolsTest {

    private final EnrichmentService enrichmentService = mock(EnrichmentService.class);
    private final CompanyEnrichmentTools tools = new CompanyEnrichmentTools(enrichmentService);

    @Test
    void enrichCompanyReturnsStructuredDataOnSuccess() {
        EnrichResponse response = sampleResponse();
        when(enrichmentService.enrich("jane@c1exchange.com")).thenReturn(response);

        EnrichToolResult result = tools.enrichCompany("jane@c1exchange.com");

        assertThat(result.success()).isTrue();
        assertThat(result.errorCode()).isNull();
        assertThat(result.data()).isEqualTo(response);
    }

    @Test
    void enrichCompanyByDomainReturnsStructuredDataOnSuccess() {
        EnrichResponse response = sampleResponse();
        when(enrichmentService.enrichByDomain("c1exchange.com")).thenReturn(response);

        EnrichToolResult result = tools.enrichCompanyByDomain("c1exchange.com");

        assertThat(result.success()).isTrue();
        assertThat(result.data()).isEqualTo(response);
    }

    @Test
    void returnsCleanErrorCodesWithoutThrowingOnValidationOrRateLimitFailures() {
        when(enrichmentService.enrich("bad-email"))
                .thenThrow(new InvalidEmailException("Email address must contain a single '@' separator"));
        when(enrichmentService.enrich("jane@gmail.com"))
                .thenThrow(new FreeEmailDomainException("gmail.com"));
        when(enrichmentService.enrichByDomain("c1exchange.com"))
                .thenThrow(new RateLimitExceededException("Too many requests"));

        EnrichToolResult invalid = tools.enrichCompany("bad-email");
        EnrichToolResult free = tools.enrichCompany("jane@gmail.com");
        EnrichToolResult rateLimited = tools.enrichCompanyByDomain("c1exchange.com");

        assertThat(invalid.success()).isFalse();
        assertThat(invalid.errorCode()).isEqualTo("INVALID_EMAIL");
        assertThat(invalid.data()).isNull();

        assertThat(free.success()).isFalse();
        assertThat(free.errorCode()).isEqualTo("WORK_EMAIL_REQUIRED");
        assertThat(free.errorMessage()).contains("gmail.com");

        assertThat(rateLimited.success()).isFalse();
        assertThat(rateLimited.errorCode()).isEqualTo("RATE_LIMITED");
    }

    private EnrichResponse sampleResponse() {
        return new EnrichResponse(
                "c1exchange.com",
                new CompanyInfo(
                        "C1X, Inc.",
                        "c1exchange.com",
                        "AdTech platform.",
                        Industry.ADVERTISING_TECHNOLOGY,
                        "MarTech",
                        "United States",
                        "Santa Clara",
                        List.of("United States", "India"),
                        CompanyType.SAAS,
                        CompanySize.SIZE_51_200,
                        BusinessModel.B2B
                ),
                List.of(),
                List.of(),
                new EnrichmentMeta("gemini-tools", "gemini-2.5-flash", "v1", false)
        );
    }
}
