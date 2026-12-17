package com.onboarding.mcp.service;

import com.onboarding.mcp.model.CompanyInfo;
import com.onboarding.mcp.model.Confidence;
import com.onboarding.mcp.model.EnrichmentResult;
import com.onboarding.mcp.model.FieldEvidence;
import com.onboarding.mcp.model.Product;
import com.onboarding.mcp.research.SourceRegistry;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Applies post-LLM output guardrails: domain ownership verification, text/length hygiene,
 * product deduplication and capping, and evidence URL verification against {@link SourceRegistry}.
 */
@Component
public class EnrichmentValidator {

    private static final Logger log = LoggerFactory.getLogger(EnrichmentValidator.class);

    static final int MAX_PRODUCTS = 10;
    static final int MAX_REGIONS = 20;
    static final int MAX_NAME_LENGTH = 120;
    static final int MAX_DESCRIPTION_LENGTH = 1000;
    static final int MAX_PRODUCT_DESCRIPTION_LENGTH = 400;
    private static final int MIN_COMPANY_DESCRIPTION_LENGTH = 15;

    private static final Set<String> PLACEHOLDER_VALUES = Set.of(
            "n/a", "na", "none", "null", "unknown", "not available", "not specified", "tbd", "-"
    );

    /**
     * Validates structural, domain, and product guardrails without re-filtering evidence
     * against a per-request {@link SourceRegistry}.
     */
    public EnrichmentResult validate(String expectedDomain, EnrichmentResult raw) {
        return validate(expectedDomain, raw, null);
    }

    /**
     * Validates all output guardrails including strict evidence URL verification against
     * {@code sourceRegistry} (when non-null).
     */
    public EnrichmentResult validate(
            String expectedDomain,
            EnrichmentResult raw,
            SourceRegistry sourceRegistry
    ) {
        String normalizedExpected = normalizeDomain(expectedDomain);
        if (normalizedExpected == null || raw == null || raw.company() == null) {
            return EnrichmentResult.empty(normalizedExpected != null ? normalizedExpected : expectedDomain);
        }

        String normalizedActual = normalizeDomain(raw.company().domain());
        if (!domainsMatch(normalizedExpected, normalizedActual)) {
            log.warn("Discarding enrichment result due to domain mismatch expected={} actual={}",
                    normalizedExpected, normalizedActual);
            return EnrichmentResult.empty(normalizedExpected);
        }

        CompanyInfo company = sanitizeCompany(normalizedExpected, raw.company());
        List<Product> products = sanitizeProducts(raw.products());
        List<FieldEvidence> evidence = sanitizeEvidence(raw.evidence(), sourceRegistry);

        return new EnrichmentResult(company, products, evidence);
    }

    /**
     * Returns {@code true} when the result holds confirmed company or product details worth caching.
     */
    public boolean hasMeaningfulData(EnrichmentResult result) {
        if (result == null) {
            return false;
        }
        boolean hasCompanyFields = result.company() != null && (
                result.company().name() != null
                        || result.company().description() != null
                        || result.company().industry() != null
        );
        boolean hasProducts = result.products() != null && !result.products().isEmpty();
        return hasCompanyFields || hasProducts;
    }

    private CompanyInfo sanitizeCompany(String expectedDomain, CompanyInfo company) {
        return new CompanyInfo(
                sanitizeText(company.name(), MAX_NAME_LENGTH),
                expectedDomain,
                sanitizeDescription(company.description()),
                company.industry(),
                sanitizeText(company.subIndustry(), MAX_NAME_LENGTH),
                sanitizeText(company.headquartersCountry(), MAX_NAME_LENGTH),
                sanitizeText(company.headquartersCity(), MAX_NAME_LENGTH),
                sanitizeRegions(company.operatingRegions()),
                company.companyType(),
                company.companySize(),
                company.businessModel()
        );
    }

    private String sanitizeDescription(String rawDescription) {
        String cleaned = sanitizeText(rawDescription, MAX_DESCRIPTION_LENGTH);
        if (cleaned == null || cleaned.length() < MIN_COMPANY_DESCRIPTION_LENGTH) {
            return null;
        }
        return cleaned;
    }

    private List<String> sanitizeRegions(List<String> rawRegions) {
        if (rawRegions == null || rawRegions.isEmpty()) {
            return List.of();
        }
        Map<String, String> deduped = new LinkedHashMap<>();
        for (String region : rawRegions) {
            String cleaned = sanitizeText(region, MAX_NAME_LENGTH);
            if (cleaned != null) {
                deduped.putIfAbsent(cleaned.toLowerCase(Locale.ROOT), cleaned);
                if (deduped.size() >= MAX_REGIONS) {
                    break;
                }
            }
        }
        return List.copyOf(deduped.values());
    }

    private List<Product> sanitizeProducts(List<Product> rawProducts) {
        if (rawProducts == null || rawProducts.isEmpty()) {
            return List.of();
        }
        Map<String, Product> deduped = new LinkedHashMap<>();
        for (Product product : rawProducts) {
            if (product == null || product.type() == null) {
                continue;
            }
            String name = sanitizeText(product.name(), MAX_NAME_LENGTH);
            String description = sanitizeText(product.description(), MAX_PRODUCT_DESCRIPTION_LENGTH);
            if (name == null || description == null) {
                continue;
            }
            deduped.putIfAbsent(name.toLowerCase(Locale.ROOT), new Product(name, description, product.type()));
            if (deduped.size() >= MAX_PRODUCTS) {
                break;
            }
        }
        return List.copyOf(deduped.values());
    }

    private List<FieldEvidence> sanitizeEvidence(
            List<FieldEvidence> rawEvidence,
            SourceRegistry sourceRegistry
    ) {
        if (rawEvidence == null || rawEvidence.isEmpty()) {
            return List.of();
        }

        Map<String, FieldEvidence> mergedByField = new LinkedHashMap<>();
        for (FieldEvidence entry : rawEvidence) {
            if (entry == null) {
                continue;
            }
            String field = sanitizeText(entry.field(), MAX_NAME_LENGTH);
            if (field == null) {
                continue;
            }

            List<String> validSources = filterSources(entry.sources(), sourceRegistry);
            Confidence confidence = resolveConfidence(entry.confidence(), validSources);

            mergedByField.merge(
                    field,
                    new FieldEvidence(field, validSources, confidence),
                    this::mergeEvidence
            );
        }
        return List.copyOf(mergedByField.values());
    }

    private FieldEvidence mergeEvidence(FieldEvidence existing, FieldEvidence incoming) {
        Set<String> combinedSources = new LinkedHashSet<>(existing.sources());
        combinedSources.addAll(incoming.sources());
        List<String> sourceList = List.copyOf(combinedSources);

        Confidence highest = highestConfidence(existing.confidence(), incoming.confidence());
        return new FieldEvidence(existing.field(), sourceList, resolveConfidence(highest, sourceList));
    }

    private List<String> filterSources(List<String> rawSources, SourceRegistry sourceRegistry) {
        if (rawSources == null || rawSources.isEmpty()) {
            return List.of();
        }
        Set<String> valid = new LinkedHashSet<>();
        for (String url : rawSources) {
            if (SourceRegistry.canonicalize(url) == null) {
                continue;
            }
            if (sourceRegistry == null || sourceRegistry.isVerified(url)) {
                valid.add(url.trim());
            }
        }
        return List.copyOf(valid);
    }

    private Confidence resolveConfidence(Confidence requested, List<String> validSources) {
        if (validSources.isEmpty()) {
            return Confidence.LOW;
        }
        return requested != null ? requested : Confidence.LOW;
    }

    private Confidence highestConfidence(Confidence first, Confidence second) {
        if (first == Confidence.HIGH || second == Confidence.HIGH) {
            return Confidence.HIGH;
        }
        if (first == Confidence.MEDIUM || second == Confidence.MEDIUM) {
            return Confidence.MEDIUM;
        }
        return Confidence.LOW;
    }

    private String normalizeDomain(String rawDomain) {
        if (rawDomain == null) {
            return null;
        }
        String trimmed = rawDomain.trim().toLowerCase(Locale.ROOT);
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.contains("://")) {
            try {
                String host = URI.create(trimmed).getHost();
                trimmed = host != null ? host.toLowerCase(Locale.ROOT) : trimmed;
            } catch (IllegalArgumentException ignored) {
                // Fall back to string cleanup below.
            }
        }
        int slashIdx = trimmed.indexOf('/');
        if (slashIdx > 0) {
            trimmed = trimmed.substring(0, slashIdx);
        }
        int colonIdx = trimmed.indexOf(':');
        if (colonIdx > 0) {
            trimmed = trimmed.substring(0, colonIdx);
        }
        if (trimmed.endsWith(".")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return stripWww(trimmed);
    }

    private boolean domainsMatch(String expected, String actual) {
        return expected != null && actual != null && Objects.equals(stripWww(expected), stripWww(actual));
    }

    private String stripWww(String host) {
        return host != null && host.startsWith("www.") ? host.substring(4) : host;
    }

    private String sanitizeText(String raw, int maxLength) {
        if (raw == null) {
            return null;
        }
        String collapsed = raw.trim().replaceAll("\\s+", " ");
        if (collapsed.isEmpty() || PLACEHOLDER_VALUES.contains(collapsed.toLowerCase(Locale.ROOT))) {
            return null;
        }
        if (collapsed.length() <= maxLength) {
            return collapsed;
        }
        return collapsed.substring(0, maxLength).trim();
    }
}
