package com.ld.dms.app.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 全局 CORS 放行来源配置：默认仅本地开发来源，生产必须显式配置可信域名，禁止使用 * 通配。
 */
@Component
@ConfigurationProperties(prefix = "dms.cors")
public class CorsProperties {

    private List<String> allowedOriginPatterns = List.of("http://localhost:*", "http://127.0.0.1:*");

    public List<String> getAllowedOriginPatterns() {
        return allowedOriginPatterns;
    }

    public void setAllowedOriginPatterns(List<String> allowedOriginPatterns) {
        this.allowedOriginPatterns = allowedOriginPatterns == null ? List.of() : allowedOriginPatterns;
    }
}
