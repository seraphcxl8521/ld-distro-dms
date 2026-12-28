package com.ld.dms.app.security.open;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.app.web.TraceIdFilter;
import com.ld.dms.common.security.PiiCryptoService;
import com.ld.dms.integration.application.channel.ChannelConfigService;
import com.ld.dms.integration.application.open.OpenNonceReplayGuard;
import com.ld.dms.integration.application.open.OpenSignatureVerifier;
import com.ld.dms.tenant.api.TenantQueryFacade;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * 开放回调过滤器装配：仅映射 /api/open/*。
 * TraceIdFilter 未声明 @Order（默认 LOWEST_PRECEDENCE），此处显式固定其 order 并置于开放回调过滤器之前，
 * 确保鉴权失败响应能从 MDC 取到 traceId；Spring Boot 会按过滤器实例去重，不会重复注册 TraceIdFilter。
 */
@Configuration
public class OpenWebFilterConfig {

    static final int TRACE_ID_FILTER_ORDER = Ordered.HIGHEST_PRECEDENCE;
    static final int OPEN_CALLBACK_AUTH_FILTER_ORDER = Ordered.HIGHEST_PRECEDENCE + 10;

    @Bean
    public FilterRegistrationBean<TraceIdFilter> traceIdFilterRegistration(TraceIdFilter traceIdFilter) {
        FilterRegistrationBean<TraceIdFilter> registration = new FilterRegistrationBean<>(traceIdFilter);
        registration.addUrlPatterns("/*");
        registration.setOrder(TRACE_ID_FILTER_ORDER);
        return registration;
    }

    @Bean
    public FilterRegistrationBean<OpenCallbackAuthFilter> openCallbackAuthFilterRegistration(
            ChannelConfigService channelConfigService,
            PiiCryptoService piiCryptoService,
            OpenSignatureVerifier openSignatureVerifier,
            OpenNonceReplayGuard openNonceReplayGuard,
            TenantQueryFacade tenantQueryFacade,
            ObjectMapper objectMapper) {
        OpenCallbackAuthFilter filter = new OpenCallbackAuthFilter(
                channelConfigService, piiCryptoService, openSignatureVerifier,
                openNonceReplayGuard, tenantQueryFacade, objectMapper);
        FilterRegistrationBean<OpenCallbackAuthFilter> registration = new FilterRegistrationBean<>(filter);
        registration.addUrlPatterns("/api/open/*");
        registration.setOrder(OPEN_CALLBACK_AUTH_FILTER_ORDER);
        return registration;
    }
}
