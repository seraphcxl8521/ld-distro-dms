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
        MockEnvironment env = validEnvironment()
                .withProperty("dms.security.sa-token-secret", "dev-only-sa-token-secret-change-me");
        ProductionSecurityValidator validator = new ProductionSecurityValidator(env);

        assertThatThrownBy(validator::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("dms.security.sa-token-secret")
                .hasMessageNotContaining("dev-only-sa-token-secret-change-me");
    }

    @Test
    void failsFastWhenOpenApiAppKeyMissing() {
        MockEnvironment env = validEnvironment().withProperty("dms.open-api.app-key", "");
        ProductionSecurityValidator validator = new ProductionSecurityValidator(env);

        assertThatThrownBy(validator::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("dms.open-api.app-key");
    }

    @Test
    void failsFastWhenOpenApiHmacSecretMissing() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("dms.security.sa-token-secret", "external-sa-token-secret")
                .withProperty("dms.security.pii-aes-gcm-master-key", "external-pii-key")
                .withProperty("dms.security.mobile-hmac-salt", "external-hmac-salt")
                .withProperty("dms.open-api.app-key", "external-app-key");
        ProductionSecurityValidator validator = new ProductionSecurityValidator(env);

        assertThatThrownBy(validator::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("dms.open-api.hmac-secret");
    }

    @Test
    void failsFastWhenOpenApiValuesArePlaceholders() {
        ProductionSecurityValidator appKeyValidator = new ProductionSecurityValidator(
                validEnvironment().withProperty("dms.open-api.app-key", "replace_me"));
        ProductionSecurityValidator hmacValidator = new ProductionSecurityValidator(
                validEnvironment().withProperty("dms.open-api.hmac-secret", "CHANGE-ME-please"));

        assertThatThrownBy(appKeyValidator::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("dms.open-api.app-key")
                .hasMessageNotContaining("replace_me");
        assertThatThrownBy(hmacValidator::afterPropertiesSet)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("dms.open-api.hmac-secret")
                .hasMessageNotContaining("CHANGE-ME-please");
    }

    @Test
    void passesWhenAllSecretsInjectedExternally() {
        ProductionSecurityValidator validator = new ProductionSecurityValidator(validEnvironment());

        assertThatNoException().isThrownBy(validator::afterPropertiesSet);
    }

    private static MockEnvironment validEnvironment() {
        return new MockEnvironment()
                .withProperty("dms.security.sa-token-secret", "external-sa-token-secret")
                .withProperty("dms.security.pii-aes-gcm-master-key", "external-pii-key")
                .withProperty("dms.security.mobile-hmac-salt", "external-hmac-salt")
                .withProperty("dms.open-api.app-key", "external-app-key")
                .withProperty("dms.open-api.hmac-secret", "external-hmac-secret");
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
