package com.ld.dms.app.config;

import org.redisson.spring.starter.RedissonAutoConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Redisson 配置修正：当本地/演示环境未设置 Redis 密码（环境变量为空字符串）时，
 * 将空白密码规范为 null，避免 Redisson 向无密码 Redis 发送 AUTH "" 导致启动失败。
 */
@Configuration
public class RedisConfig {

    @Bean
    public RedissonAutoConfigurationCustomizer blankPasswordNormalizer() {
        return config -> {
            if (config.isSingleConfig()) {
                String password = config.useSingleServer().getPassword();
                if (password != null && password.isBlank()) {
                    config.useSingleServer().setPassword(null);
                }
            }
        };
    }
}
