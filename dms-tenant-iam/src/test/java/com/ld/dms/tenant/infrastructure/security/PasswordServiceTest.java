package com.ld.dms.tenant.infrastructure.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordServiceTest {

    private final PasswordService passwordService = new PasswordService();

    @Test
    void encodeProducesSaltedBcryptHashThatMatchesRawPassword() {
        String hash = passwordService.encode("s3cret-pass");
        String otherHash = passwordService.encode("s3cret-pass");

        assertThat(hash).startsWith("$2").isNotEqualTo("s3cret-pass").isNotEqualTo(otherHash);
        assertThat(passwordService.matches("s3cret-pass", hash)).isTrue();
        assertThat(passwordService.matches("wrong-pass", hash)).isFalse();
    }

    @Test
    void matchesReturnsFalseForNullBlankOrInvalidHash() {
        assertThat(passwordService.matches(null, passwordService.encode("x"))).isFalse();
        assertThat(passwordService.matches("x", null)).isFalse();
        assertThat(passwordService.matches("x", "  ")).isFalse();
        assertThat(passwordService.matches("x", "not-a-bcrypt-hash")).isFalse();
    }
}
