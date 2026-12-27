package com.ld.dms.app.security;

import cn.dev33.satoken.interceptor.SaInterceptor;
import com.ld.dms.tenant.api.TenantQueryFacade;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 三通道 MVC 拦截器装配：order 1 解析通道并绑定 TenantContext，order 2 再执行 Sa-Token 注解鉴权，
 * 确保 @SaCheckPermission / @SaCheckRole 在租户上下文就绪后读取权限。
 */
@Configuration
public class IamWebMvcConfig implements WebMvcConfigurer {

    private static final String[] CHANNEL_PATTERNS = {"/api/platform/**", "/api/tenant/**", "/api/distributor/**"};

    private final IamChannelInterceptor iamChannelInterceptor;

    public IamWebMvcConfig(TenantQueryFacade tenantQueryFacade) {
        this.iamChannelInterceptor = new IamChannelInterceptor(tenantQueryFacade);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(iamChannelInterceptor)
                .addPathPatterns(CHANNEL_PATTERNS)
                .order(1);
        registry.addInterceptor(new SaInterceptor())
                .addPathPatterns(CHANNEL_PATTERNS)
                .order(2);
    }
}
