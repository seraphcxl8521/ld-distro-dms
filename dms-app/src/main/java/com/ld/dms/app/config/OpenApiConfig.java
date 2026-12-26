package com.ld.dms.app.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI dmsOpenApi() {
        return new OpenAPI().info(new Info()
                .title("ld-distro-dms API")
                .description("多租户 B2B2C 多级分销商管理系统四通道接口")
                .version("0.1.0"));
    }
}
