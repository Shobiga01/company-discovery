package com.onboarding.mcp.api;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.onboarding.mcp.exception.FreeEmailDomainException;
import com.onboarding.mcp.exception.InvalidEmailException;
import com.onboarding.mcp.exception.RateLimitExceededException;
import com.onboarding.mcp.model.BusinessModel;
import com.onboarding.mcp.model.CompanyInfo;
import com.onboarding.mcp.model.CompanySize;
import com.onboarding.mcp.model.CompanyType;
import com.onboarding.mcp.model.Confidence;
import com.onboarding.mcp.model.FieldEvidence;
import com.onboarding.mcp.model.Industry;
import com.onboarding.mcp.model.Product;
import com.onboarding.mcp.model.ProductType;
import com.onboarding.mcp.service.EnrichmentService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(EnrichmentController.class)
class EnrichmentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EnrichmentService enrichmentService;

    @Test
    void returnsEnrichmentResponseForValidEmail() throws Exception {
        EnrichResponse response = new EnrichResponse(
                "c1exchange.com",
                new CompanyInfo(
                        "C1X, Inc.",
                        "c1exchange.com",
                        "AdTech platform.",
                        Industry.ADVERTISING_TECHNOLOGY,
                        "MarTech",
                        "India",
                        "Pune",
                        List.of("India", "United States"),
                        CompanyType.SAAS,
                        CompanySize.SIZE_51_200,
                        BusinessModel.B2B
                ),
                List.of(new Product("AI Campaign Builder", "Creates campaigns.", ProductType.PRODUCT)),
                List.of(new FieldEvidence("company.description", List.of("https://c1exchange.com"), Confidence.HIGH)),
                new EnrichmentMeta("gemini-tools", "gemini-2.5-flash", "v1", false)
        );
        given(enrichmentService.enrich("jane@c1exchange.com")).willReturn(response);

        mockMvc.perform(post("/api/enrich")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"jane@c1exchange.com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.domain").value("c1exchange.com"))
                .andExpect(jsonPath("$.company.name").value("C1X, Inc."))
                .andExpect(jsonPath("$.products[0].type").value("PRODUCT"))
                .andExpect(jsonPath("$.meta.provider").value("gemini-tools"))
                .andExpect(jsonPath("$.meta.cached").value(false));
    }

    @Test
    void returns400WhenEmailIsBlank() throws Exception {
        mockMvc.perform(post("/api/enrich")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void returns400WhenEmailFormatIsInvalid() throws Exception {
        given(enrichmentService.enrich("bad-email"))
                .willThrow(new InvalidEmailException("Email address must contain a single '@' separator"));

        mockMvc.perform(post("/api/enrich")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"bad-email\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_EMAIL"));
    }

    @Test
    void returns422WhenWorkEmailIsRequired() throws Exception {
        given(enrichmentService.enrich("jane@gmail.com"))
                .willThrow(new FreeEmailDomainException("gmail.com"));

        mockMvc.perform(post("/api/enrich")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"jane@gmail.com\"}"))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("WORK_EMAIL_REQUIRED"))
                .andExpect(jsonPath("$.message").value("Work email required. Personal or temporary email domains (such as gmail.com) are not supported."));
    }

    @Test
    void returns429WhenRateLimited() throws Exception {
        given(enrichmentService.enrich("jane@c1exchange.com"))
                .willThrow(new RateLimitExceededException("Rate limit exceeded"));

        mockMvc.perform(post("/api/enrich")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"jane@c1exchange.com\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    }
}
