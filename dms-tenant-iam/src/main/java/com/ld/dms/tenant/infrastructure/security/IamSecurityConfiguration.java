package com.ld.dms.tenant.infrastructure.security;

import com.ld.dms.common.security.PasswordService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * IAM 安全组件装配：复用 dms-common 的 PasswordService。
 */
@Configuration
public class IamSecurityConfiguration {

    @Bean
    public PasswordService passwordService() {
        return new PasswordService();
    }
}
