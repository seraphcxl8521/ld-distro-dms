package com.ld.dms.app.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatNoException;

class ProductionSecurityValidatorTest {

    @Test
    void failsFastWhenRequiredSecretMissing() {
        MockEnvironment env = new MockEnvironment();
        ProductionSecurityValidator validator = new ProductionSecurityValidator(env);

        assertThatThrownBy(validator::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("dms.security.sa-token-secret");
    }

    @Test
    void failsFastWhenDevDefaultValueUsed() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("dms.security.sa-token-secret", "dev-only-sa-token-secret-change-me")
                .withProperty("dms.security.pii-aes-gcm-master-key", "real-value")
                .withProperty("dms.security.mobile-hmac-salt", "real-salt");
        ProductionSecurityValidator validator = new ProductionSecurityValidator(env);

        assertThatThrownBy(validator::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("dms.security.sa-token-secret");
    }

    @Test
    void passesWhenAllSecretsInjectedExternally() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("dms.security.sa-token-secret", "external-sa-token-secret")
                .withProperty("dms.security.pii-aes-gcm-master-key", "external-pii-key")
                .withProperty("dms.security.mobile-hmac-salt", "external-hmac-salt");
        ProductionSecurityValidator validator = new ProductionSecurityValidator(env);

        assertThatNoException().isThrownBy(validator::afterPropertiesSet);
    }

    @Test
    void demoSeedGuardRejectsDemoDataLocationInProd() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("spring.sql.init.data-locations", "classpath:db/demo/demo_seed.sql");
        DemoSeedGuard guard = new DemoSeedGuard(env);

        assertThatThrownBy(guard::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("db/demo");
    }
}
