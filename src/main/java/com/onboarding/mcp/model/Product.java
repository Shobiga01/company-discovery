package com.onboarding.mcp.model;


public record Product(
        String name,
        String description,
        ProductType type
) {
}
