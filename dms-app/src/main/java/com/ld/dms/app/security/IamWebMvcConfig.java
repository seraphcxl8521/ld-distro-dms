package com.ld.dms.app.security;

import cn.dev33.satoken.interceptor.SaInterceptor;
import com.ld.dms.app.config.CorsProperties;
import com.ld.dms.distributor.api.DistributorStatusFacade;
import com.ld.dms.tenant.api.TenantQueryFacade;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

/**
 * 三通道 MVC 拦截器装配：order 1 解析通道并绑定 TenantContext，order 2 再执行 Sa-Token 注解鉴权，
 * 确保 @SaCheckPermission / @SaCheckRole 在租户上下文就绪后读取权限。
 * 同时为 /api/** 配置可参数化的安全 CORS：默认仅放行本地开发来源，不允许携带凭证。
 */
@Configuration
public class IamWebMvcConfig implements WebMvcConfigurer {

    private static final String[] CHANNEL_PATTERNS = {"/api/platform/**", "/api/tenant/**", "/api/distributor/**"};
    private static final String[] CORS_PATTERNS = {"/api/**"};
    private static final String[] CORS_METHODS = {"GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"};
    private static final String[] CORS_HEADERS = {
            "Authorization", "Content-Type", "X-Trace-Id", "X-App-Key", "X-Timestamp", "X-Nonce", "X-Event-Id",
            "X-Signature"};

    private final IamChannelInterceptor iamChannelInterceptor;
    private final CorsProperties corsProperties;

    public IamWebMvcConfig(TenantQueryFacade tenantQueryFacade, CorsProperties corsProperties) {
        this.iamChannelInterceptor = new IamChannelInterceptor(tenantQueryFacade);
        this.corsProperties = corsProperties;
    }

    @Autowired
    public IamWebMvcConfig(TenantQueryFacade tenantQueryFacade, CorsProperties corsProperties,
            ObjectProvider<DistributorStatusFacade> distributorStatusFacadeProvider) {
        this.iamChannelInterceptor = new IamChannelInterceptor(tenantQueryFacade, distributorStatusFacadeProvider);
        this.corsProperties = corsProperties;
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

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        List<String> patterns = corsProperties.getAllowedOriginPatterns();
        for (String pathPattern : CORS_PATTERNS) {
            CorsRegistration registration = registry.addMapping(pathPattern)
                    .allowedMethods(CORS_METHODS)
                    .allowedHeaders(CORS_HEADERS)
                    .exposedHeaders("X-Trace-Id")
                    .maxAge(3600);
            if (patterns.isEmpty()) {
                // setAllowedOriginPatterns 空列表会保留默认的 "*"，必须显式清空为拒绝全部来源
                registration.allowedOrigins();
            } else {
                registration.allowedOriginPatterns(patterns.toArray(String[]::new));
            }
        }
    }
}
