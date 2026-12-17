package com.onboarding.mcp.service;

import com.onboarding.mcp.exception.FreeEmailDomainException;
import com.onboarding.mcp.exception.InvalidEmailException;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;


@Component
public class DomainResolver {

    private static final int MAX_EMAIL_LENGTH = 254;
    private static final Pattern LOCAL_PART_PATTERN =
            Pattern.compile("^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+$");
    private static final Pattern DOMAIN_PATTERN =
            Pattern.compile("^(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}$");

    private final Set<String> blockedDomains;

    public DomainResolver() {
        this.blockedDomains = loadBlockedDomains();
    }

   
    public String resolveWorkDomain(String rawEmail) {
        if (rawEmail == null) {
            throw new InvalidEmailException("Email address is required");
        }

        String trimmed = rawEmail.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_EMAIL_LENGTH) {
            throw new InvalidEmailException("Email address is invalid");
        }

        int atIndex = trimmed.indexOf('@');
        if (atIndex <= 0 || atIndex != trimmed.lastIndexOf('@')) {
            throw new InvalidEmailException("Email address must contain a single '@' separator");
        }

        String localPart = trimmed.substring(0, atIndex);
        if (localPart.length() > 64
                || localPart.startsWith(".")
                || localPart.endsWith(".")
                || localPart.contains("..")
                || !LOCAL_PART_PATTERN.matcher(localPart).matches()) {
            throw new InvalidEmailException("Email local part is invalid");
        }

        String domain = resolveDomain(trimmed.substring(atIndex + 1));

        return domain;
    }

 
    public String resolveDomain(String rawDomain) {
        if (rawDomain == null || rawDomain.isBlank()) {
            throw new InvalidEmailException("Domain is required");
        }
        String domain = normalizeDomain(rawDomain);
        if (domain.startsWith("www.")) {
            domain = domain.substring(4);
        }
        if (!DOMAIN_PATTERN.matcher(domain).matches()) {
            throw new InvalidEmailException("Domain format is invalid");
        }
        if (blockedDomains.contains(domain)) {
            throw new FreeEmailDomainException(domain);
        }
        return domain;
    }

  
    public String maskEmail(String rawEmail) {
        if (rawEmail == null || rawEmail.isBlank()) {
            return "***";
        }
        String trimmed = rawEmail.trim();
        int atIndex = trimmed.indexOf('@');
        if (atIndex <= 0) {
            return "***";
        }
        String domain = normalizeDomain(trimmed.substring(atIndex + 1));
        return trimmed.charAt(0) + "***@" + domain;
    }

    private String normalizeDomain(String rawDomain) {
        String normalized = rawDomain.trim().toLowerCase(Locale.ROOT);
        if (normalized.endsWith(".")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    private Set<String> loadBlockedDomains() {
        ClassPathResource resource = new ClassPathResource("disposable-and-free-domains.txt");
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8))) {
            return reader.lines()
                    .map(String::trim)
                    .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                    .map(line -> line.toLowerCase(Locale.ROOT))
                    .collect(Collectors.toUnmodifiableSet());
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to load blocked domain list", ex);
        }
    }
}
