package com.ld.dms.app.config;

import com.ld.dms.common.security.PiiCryptoService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * PII 加密装配：主密钥与盲索引盐来自 dms.security 配置，生产环境由外部环境变量注入。
 */
@Configuration
public class PiiCryptoConfig {

    @Bean
    public PiiCryptoService piiCryptoService(
            @Value("${dms.security.pii-aes-gcm-master-key}") String masterKey,
            @Value("${dms.security.mobile-hmac-salt}") String hmacSalt) {
        return new PiiCryptoService(masterKey, hmacSalt);
    }
}
