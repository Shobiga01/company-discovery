package com.onboarding.mcp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.onboarding.mcp.exception.FreeEmailDomainException;
import com.onboarding.mcp.exception.InvalidEmailException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DomainResolverTest {

    private final DomainResolver resolver = new DomainResolver();

    @Test
    void extractsAndNormalizesCorporateDomain() {
        assertThat(resolver.resolveWorkDomain("  Jane.Doe@C1Exchange.COM. "))
                .isEqualTo("c1exchange.com");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "not-an-email", "a@b", "user@", "@company.com", "a@b@c.com", ".user@company.com", "user@company..com"})
    void rejectsInvalidEmails(String badEmail) {
        assertThatThrownBy(() -> resolver.resolveWorkDomain(badEmail))
                .isInstanceOf(InvalidEmailException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"jane@gmail.com", "john@Outlook.COM", "test@mailinator.com", "user@yopmail.com", "founder@proton.me"})
    void rejectsPersonalAndDisposableDomains(String blockedEmail) {
        assertThatThrownBy(() -> resolver.resolveWorkDomain(blockedEmail))
                .isInstanceOf(FreeEmailDomainException.class)
                .hasMessageContaining("Work email required");
    }

    @Test
    void masksEmailLocalPartForLogging() {
        assertThat(resolver.maskEmail("jane@C1Exchange.com")).isEqualTo("j***@c1exchange.com");
        assertThat(resolver.maskEmail("invalid")).isEqualTo("***");
    }

    @Test
    void resolvesAndNormalizesRawCorporateDomains() {
        assertThat(resolver.resolveDomain("  www.C1Exchange.COM. ")).isEqualTo("c1exchange.com");
        assertThatThrownBy(() -> resolver.resolveDomain("gmail.com"))
                .isInstanceOf(FreeEmailDomainException.class);
        assertThatThrownBy(() -> resolver.resolveDomain("not-a-domain"))
                .isInstanceOf(InvalidEmailException.class);
    }
}
