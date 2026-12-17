package com.onboarding.mcp.model;

/**
 * A product or service offering explicitly identified for the company.
 */
public record Product(
        String name,
        String description,
        ProductType type
) {
}
