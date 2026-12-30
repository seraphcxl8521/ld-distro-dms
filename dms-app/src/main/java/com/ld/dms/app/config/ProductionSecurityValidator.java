package com.ld.dms.app.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * 生产环境启动强校验：缺失或使用开发默认密钥时直接 Fail-Fast 拒绝启动。
 */
@Component
@Profile("prod")
public class ProductionSecurityValidator implements InitializingBean {

    private static final List<String> REQUIRED_SECRET_KEYS = List.of(
            "dms.security.sa-token-secret",
            "dms.security.pii-aes-gcm-master-key",
            "dms.security.mobile-hmac-salt",
            "dms.open-api.app-key",
            "dms.open-api.hmac-secret"
    );

    private static final List<String> FORBIDDEN_PLACEHOLDER_TOKENS = List.of(
            "replace_me",
            "dev-only",
            "change-me"
    );

    private static final String OAUTH_ENABLED_KEY = "cxl.ai.oauth.enabled";
    private static final String OAUTH_JWT_SECRET_KEY = "cxl.ai.oauth.jwt-secret";
    private static final String OAUTH_ISSUER_KEY = "cxl.ai.oauth.issuer";
    private static final int MIN_OAUTH_JWT_SECRET_BYTES = 32;

    private final Environment environment;

    public ProductionSecurityValidator(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void afterPropertiesSet() {
        for (String key : REQUIRED_SECRET_KEYS) {
            String value = environment.getProperty(key);
            if (value == null || value.isBlank() || isPlaceholder(value)) {
                throw new IllegalStateException("生产环境缺少或使用了开发默认密钥：" + key);
            }
        }
        if (environment.getProperty(OAUTH_ENABLED_KEY, Boolean.class, true)) {
            validateOAuth();
        }
    }

    private void validateOAuth() {
        String jwtSecret = environment.getProperty(OAUTH_JWT_SECRET_KEY);
        if (jwtSecret == null || jwtSecret.isBlank() || isPlaceholder(jwtSecret)
                || jwtSecret.getBytes(StandardCharsets.UTF_8).length < MIN_OAUTH_JWT_SECRET_BYTES) {
            throw new IllegalStateException(
                    "生产环境启用 OAuth 时必须注入至少 32 字节的非占位密钥：" + OAUTH_JWT_SECRET_KEY);
        }
        String issuer = environment.getProperty(OAUTH_ISSUER_KEY);
        if (issuer == null || issuer.isBlank()) {
            throw new IllegalStateException("生产环境启用 OAuth 时必须配置 Issuer：" + OAUTH_ISSUER_KEY);
        }
    }

    private static boolean isPlaceholder(String value) {
        String normalized = value.toLowerCase(Locale.ROOT);
        return FORBIDDEN_PLACEHOLDER_TOKENS.stream().anyMatch(normalized::contains);
    }
}
