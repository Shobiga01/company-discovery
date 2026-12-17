package com.onboarding.mcp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.onboarding.mcp.model.BusinessModel;
import com.onboarding.mcp.model.CompanyInfo;
import com.onboarding.mcp.model.CompanySize;
import com.onboarding.mcp.model.CompanyType;
import com.onboarding.mcp.model.Confidence;
import com.onboarding.mcp.model.EnrichmentResult;
import com.onboarding.mcp.model.FieldEvidence;
import com.onboarding.mcp.model.Industry;
import com.onboarding.mcp.model.Product;
import com.onboarding.mcp.model.ProductType;
import com.onboarding.mcp.research.SourceRegistry;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class EnrichmentValidatorTest {

    private final EnrichmentValidator validator = new EnrichmentValidator();

    @Test
    void discardsResultWhenDomainDoesNotMatchExpectedDomain() {
        EnrichmentResult mismatched = new EnrichmentResult(
                new CompanyInfo(
                        "Wrong Co",
                        "othercompany.com",
                        "Some unrelated company description.",
                        Industry.SOFTWARE_AND_TECHNOLOGY,
                        null, null, null, List.of(),
                        CompanyType.SAAS, CompanySize.SIZE_11_50, BusinessModel.B2B
                ),
                List.of(new Product("Widget", "A widget product.", ProductType.PRODUCT)),
                List.of(new FieldEvidence("company.name", List.of("https://othercompany.com"), Confidence.HIGH))
        );

        SourceRegistry registry = new SourceRegistry();
        registry.recordUrl("https://othercompany.com");

        EnrichmentResult validated = validator.validate("c1exchange.com", mismatched, registry);

        assertThat(validated.company().domain()).isEqualTo("c1exchange.com");
        assertThat(validated.company().name()).isNull();
        assertThat(validated.products()).isEmpty();
        assertThat(validated.evidence()).isEmpty();
        assertThat(validator.hasMeaningfulData(validated)).isFalse();
    }

    @Test
    void acceptsNormalizedWwwOrUrlShapedDomainFromModel() {
        EnrichmentResult raw = new EnrichmentResult(
                new CompanyInfo(
                        "  C1X, Inc. ",
                        "https://www.c1exchange.com/",
                        "C1X develops advertising technology software.",
                        Industry.ADVERTISING_TECHNOLOGY,
                        "N/A",
                        "India",
                        "unknown",
                        List.of("India", "india", "United States", "N/A"),
                        CompanyType.SAAS,
                        CompanySize.SIZE_51_200,
                        BusinessModel.B2B
                ),
                List.of(),
                List.of()
        );

        EnrichmentResult validated = validator.validate("c1exchange.com", raw);

        assertThat(validated.company().domain()).isEqualTo("c1exchange.com");
        assertThat(validated.company().name()).isEqualTo("C1X, Inc.");
        assertThat(validated.company().subIndustry()).isNull();
        assertThat(validated.company().headquartersCity()).isNull();
        assertThat(validated.company().operatingRegions()).containsExactly("India", "United States");
        assertThat(validator.hasMeaningfulData(validated)).isTrue();
    }

    @Test
    void filtersUnverifiedUrlsAgainstSourceRegistryAndDowngradesConfidence() {
        SourceRegistry registry = new SourceRegistry();
        registry.recordUrl("https://www.c1exchange.com/");

        EnrichmentResult raw = new EnrichmentResult(
                baseCompany("c1exchange.com"),
                List.of(),
                List.of(
                        new FieldEvidence(
                                "company.description",
                                List.of("https://c1exchange.com", "https://invented.example.com/fake", "javascript:alert(1)"),
                                Confidence.HIGH
                        ),
                        new FieldEvidence(
                                "company.companySize",
                                List.of("https://unvisited-linkedin.com/c1x"),
                                Confidence.HIGH
                        )
                )
        );

        EnrichmentResult validated = validator.validate("c1exchange.com", raw, registry);

        assertThat(validated.evidence()).hasSize(2);
        assertThat(validated.evidence().get(0).sources()).containsExactly("https://c1exchange.com");
        assertThat(validated.evidence().get(0).confidence()).isEqualTo(Confidence.HIGH);

        assertThat(validated.evidence().get(1).sources()).isEmpty();
        assertThat(validated.evidence().get(1).confidence()).isEqualTo(Confidence.LOW);
    }

    @Test
    void deduplicatesAndCapsProductsAtTenAndDropsInvalidEntries() {
        List<Product> rawProducts = new ArrayList<>();
        rawProducts.add(new Product("AI Campaign Builder", "Automates media buying.", ProductType.PRODUCT));
        rawProducts.add(new Product("ai campaign builder", "Duplicate name.", ProductType.PRODUCT));
        rawProducts.add(new Product("   ", "Blank name should be dropped.", ProductType.PRODUCT));
        rawProducts.add(new Product("Null Type", "Missing type.", null));
        for (int i = 2; i <= 12; i++) {
            rawProducts.add(new Product("Offering " + i, "Description for offering " + i, ProductType.SERVICE));
        }

        EnrichmentResult raw = new EnrichmentResult(baseCompany("c1exchange.com"), rawProducts, List.of());

        EnrichmentResult validated = validator.validate("c1exchange.com", raw);

        assertThat(validated.products()).hasSize(EnrichmentValidator.MAX_PRODUCTS);
        assertThat(validated.products().getFirst().name()).isEqualTo("AI Campaign Builder");
    }

    @Test
    void clearsShortOrPlaceholderDescriptions() {
        CompanyInfo shortDesc = new CompanyInfo(
                "Acme", "acme.com", "Too short", Industry.SOFTWARE_AND_TECHNOLOGY,
                null, null, null, List.of(), null, null, null
        );
        EnrichmentResult validated = validator.validate(
                "acme.com",
                new EnrichmentResult(shortDesc, List.of(), List.of())
        );

        assertThat(validated.company().description()).isNull();
    }

    private CompanyInfo baseCompany(String domain) {
        return new CompanyInfo(
                "C1X, Inc.",
                domain,
                "C1X develops advertising and marketing technology platforms.",
                Industry.ADVERTISING_TECHNOLOGY,
                "MarTech",
                "India",
                "Pune",
                List.of("India"),
                CompanyType.SAAS,
                CompanySize.SIZE_51_200,
                BusinessModel.B2B
        );
    }
}
