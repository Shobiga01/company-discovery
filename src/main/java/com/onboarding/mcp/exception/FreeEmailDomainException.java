package com.onboarding.mcp.exception;

/**
 * Thrown when an email uses a personal or temporary domain instead of a corporate domain.
 */
public class FreeEmailDomainException extends RuntimeException {
    private final String domain;

    public FreeEmailDomainException(String domain) {
        super("Work email required. Personal or temporary email domains (such as " + domain + ") are not supported.");
        this.domain = domain;
    }

    public String getDomain() {
        return domain;
    }
}
