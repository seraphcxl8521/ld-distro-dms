package com.ld.dms.app.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 生产环境启动强校验：缺失或使用开发默认密钥时直接 Fail-Fast 拒绝启动。
 */
@Component
@Profile("prod")
public class ProductionSecurityValidator implements InitializingBean {

    private static final List<String> REQUIRED_SECRET_KEYS = List.of(
            "dms.security.sa-token-secret",
            "dms.security.pii-aes-gcm-master-key",
            "dms.security.mobile-hmac-salt"
    );

    private static final List<String> FORBIDDEN_DEFAULT_VALUES = List.of(
            "dev-only-sa-token-secret-change-me",
            "dev-only-pii-key-change-me",
            "dev-only-mobile-hmac-salt"
    );

    private final Environment environment;

    public ProductionSecurityValidator(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void afterPropertiesSet() {
        for (String key : REQUIRED_SECRET_KEYS) {
            String value = environment.getProperty(key);
            if (value == null || value.isBlank() || FORBIDDEN_DEFAULT_VALUES.contains(value)) {
                throw new IllegalStateException("生产环境缺少或使用了开发默认密钥：" + key);
            }
        }
    }
}
