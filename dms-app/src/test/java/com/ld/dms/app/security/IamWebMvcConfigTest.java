package com.ld.dms.app.security;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.spring.SaTokenContextForSpringInJakartaServlet;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.cors.DefaultCorsProcessor;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.handler.MappedInterceptor;
import cn.dev33.satoken.stp.StpInterface;
import com.ld.dms.app.config.CorsProperties;
import com.ld.dms.app.web.GlobalExceptionHandler;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class IamWebMvcConfigTest {

    private final TenantQueryFacade tenantQueryFacade = mock(TenantQueryFacade.class);
    private final CorsProperties corsProperties = new CorsProperties();
    private final IamWebMvcConfig config = new IamWebMvcConfig(tenantQueryFacade, corsProperties);
    private StpInterface previousStpInterface;
    private SaTokenContext previousSaTokenContext;

    @BeforeEach
    void setUp() {
        previousStpInterface = cn.dev33.satoken.SaManager.getStpInterface();
        previousSaTokenContext = cn.dev33.satoken.SaManager.getSaTokenContext();
        cn.dev33.satoken.SaManager.setSaTokenContext(new SaTokenContextForSpringInJakartaServlet());
    }

    @AfterEach
    void tearDown() {
        cn.dev33.satoken.SaManager.setStpInterface(previousStpInterface);
        cn.dev33.satoken.SaManager.setSaTokenContext(previousSaTokenContext);
        TenantContext.clear();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void channelInterceptorRunsBeforeSaInterceptor() {
        ExposedInterceptorRegistry registry = new ExposedInterceptorRegistry();

        config.addInterceptors(registry);

        List<Object> interceptors = registry.ordered();
        assertThat(interceptors).hasSize(2);
        assertThat(((MappedInterceptor) interceptors.get(0)).getInterceptor()).isInstanceOf(IamChannelInterceptor.class);
        assertThat(((MappedInterceptor) interceptors.get(1)).getInterceptor()).isInstanceOf(SaInterceptor.class);
    }

    @Test
    void annotationPermissionCheckSeesTenantContextBoundByChannelInterceptor() throws Exception {
        String token = issueTenantToken(20L, 42L);
        when(tenantQueryFacade.isTenantActive(42L)).thenReturn(true);
        cn.dev33.satoken.SaManager.setStpInterface(new StpInterface() {
            @Override
            public List<String> getPermissionList(Object loginId, String loginType) {
                return Long.valueOf(42L).equals(TenantContext.getTenantId()) ? List.of("iam:user:read") : List.of();
            }

            @Override
            public List<String> getRoleList(Object loginId, String loginType) {
                return List.of();
            }
        });
        MockMvc mockMvc = mockMvc();

        mockMvc.perform(get("/api/tenant/v1/probe").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(42));
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void annotationPermissionCheckReturnsForbiddenWithoutPermissionAndClearsContext() throws Exception {
        String token = issueTenantToken(20L, 42L);
        when(tenantQueryFacade.isTenantActive(42L)).thenReturn(true);
        cn.dev33.satoken.SaManager.setStpInterface(new StpInterface() {
            @Override
            public List<String> getPermissionList(Object loginId, String loginType) {
                return List.of();
            }

            @Override
            public List<String> getRoleList(Object loginId, String loginType) {
                return List.of();
            }
        });
        MockMvc mockMvc = mockMvc();

        mockMvc.perform(get("/api/tenant/v1/probe").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void crossChannelTokenIsRejectedBeforeControllerRuns() throws Exception {
        String platformToken = withSaContext(null, () -> {
            IamStpKit.PLATFORM.login(10L);
            return IamStpKit.PLATFORM.getTokenValue();
        });

        mockMvc().perform(get("/api/tenant/v1/probe").header("Authorization", "Bearer " + platformToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300))
                .andExpect(jsonPath("$.message").value("跨通道无权访问租户接口"));
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void corsPreflightAllowsConfiguredLocalOriginAndRejectsUnknownOrigin() throws Exception {
        Map<String, org.springframework.web.cors.CorsConfiguration> corsConfigurations = corsConfigurations();
        assertThat(corsConfigurations).containsKey("/api/**");
        org.springframework.web.cors.CorsConfiguration cors = corsConfigurations.get("/api/**");
        assertThat(cors.getAllowedMethods()).containsExactly("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS");
        assertThat(cors.getAllowedHeaders()).containsExactly("Authorization", "Content-Type", "X-Trace-Id",
                "X-App-Key", "X-Timestamp", "X-Nonce", "X-Event-Id", "X-Signature");
        assertThat(cors.getExposedHeaders()).containsExactly("X-Trace-Id");
        assertThat(cors.getMaxAge()).isEqualTo(3600L);
        assertThat(cors.getAllowCredentials()).isNotEqualTo(Boolean.TRUE);
        assertThat(cors.checkOrigin("https://evil.example.com")).isNull();

        DefaultCorsProcessor processor = new DefaultCorsProcessor();

        MockHttpServletRequest allowed = new MockHttpServletRequest("OPTIONS", "/api/tenant/v1/probe");
        allowed.addHeader("Origin", "http://localhost:5173");
        allowed.addHeader("Access-Control-Request-Method", "GET");
        allowed.addHeader("Access-Control-Request-Headers", "Authorization, Content-Type");
        MockHttpServletResponse allowedResponse = new MockHttpServletResponse();

        boolean allowedResult = processor.processRequest(cors, allowed, allowedResponse);

        assertThat(allowedResult).isTrue();
        assertThat(allowedResponse.getStatus()).isEqualTo(200);
        assertThat(allowedResponse.getHeader("Access-Control-Allow-Origin")).isEqualTo("http://localhost:5173");
        assertThat(allowedResponse.getHeader("Access-Control-Allow-Credentials")).isNull();
        assertThat(allowedResponse.getHeader("Access-Control-Allow-Methods"))
                .contains("GET").contains("POST").contains("PUT").contains("PATCH")
                .contains("DELETE").contains("OPTIONS");
        assertThat(allowedResponse.getHeader("Access-Control-Allow-Headers"))
                .contains("Authorization").contains("Content-Type");

        MockHttpServletRequest rejected = new MockHttpServletRequest("OPTIONS", "/api/tenant/v1/probe");
        rejected.addHeader("Origin", "https://evil.example.com");
        rejected.addHeader("Access-Control-Request-Method", "GET");
        MockHttpServletResponse rejectedResponse = new MockHttpServletResponse();

        boolean rejectedResult = processor.processRequest(cors, rejected, rejectedResponse);

        assertThat(rejectedResult).isFalse();
        assertThat(rejectedResponse.getStatus()).isEqualTo(403);
        assertThat(rejectedResponse.getHeader("Access-Control-Allow-Origin")).isNull();
    }

    @Test
    void corsPreflightOptionsPassesThroughMvcInterceptorsWithoutToken() throws Exception {
        Map<String, org.springframework.web.cors.CorsConfiguration> corsConfigurations = corsConfigurations();
        MockHttpServletRequest request = new MockHttpServletRequest("OPTIONS", "/api/tenant/v1/probe");
        request.addHeader("Origin", "http://127.0.0.1:5173");
        request.addHeader("Access-Control-Request-Method", "GET");
        request.addHeader("Access-Control-Request-Headers", "Authorization");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean corsOk = new DefaultCorsProcessor()
                .processRequest(corsConfigurations.get("/api/**"), request, response);
        assertThat(corsOk).isTrue();
        assertThat(new IamChannelInterceptor(tenantQueryFacade).preHandle(request, response, new Object())).isTrue();
        assertThat(new SaInterceptor().preHandle(request, response, new Object())).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Access-Control-Allow-Origin")).isEqualTo("http://127.0.0.1:5173");
        verifyNoInteractions(tenantQueryFacade);
    }

    @Test
    void corsRejectsAllOriginsWhenConfiguredListIsEmpty() {
        CorsProperties empty = new CorsProperties();
        empty.setAllowedOriginPatterns(List.of());
        IamWebMvcConfig restricted = new IamWebMvcConfig(tenantQueryFacade, empty);
        ExposedCorsRegistry registry = new ExposedCorsRegistry();

        restricted.addCorsMappings(registry);

        org.springframework.web.cors.CorsConfiguration cors = registry.configurations().get("/api/**");
        assertThat(cors.getAllowedOrigins()).isEmpty();
        assertThat(cors.checkOrigin("http://localhost:5173")).isNull();
        assertThat(cors.checkOrigin("https://evil.example.com")).isNull();
    }

    private Map<String, org.springframework.web.cors.CorsConfiguration> corsConfigurations() {
        ExposedCorsRegistry registry = new ExposedCorsRegistry();
        config.addCorsMappings(registry);
        return registry.configurations();
    }

    private static final class ExposedCorsRegistry extends CorsRegistry {
        Map<String, org.springframework.web.cors.CorsConfiguration> configurations() {
            return getCorsConfigurations();
        }
    }

    private MockMvc mockMvc() {
        return MockMvcBuilders.standaloneSetup(new ProbeController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .addMappedInterceptors(new String[]{"/api/tenant/**"},
                        new IamChannelInterceptor(tenantQueryFacade), new SaInterceptor())
                .build();
    }

    private static String issueTenantToken(long userId, long tenantId) {
        return withSaContext(null, () -> {
            IamStpKit.TENANT.login(userId);
            IamStpKit.TENANT.getTokenSession().set(IamStpKit.SESSION_TENANT_ID, tenantId);
            return IamStpKit.TENANT.getTokenValue();
        });
    }

    private static <T> T withSaContext(String bearerToken, Supplier<T> action) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (bearerToken != null) {
            request.addHeader("Authorization", "Bearer " + bearerToken);
        }
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(request, new MockHttpServletResponse()));
        try {
            return action.get();
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }

    private static final class ExposedInterceptorRegistry extends InterceptorRegistry {
        @SuppressWarnings("unchecked")
        List<Object> ordered() {
            return (List<Object>) (List<?>) getInterceptors();
        }
    }

    @RestController
    static class ProbeController {
        @SaCheckPermission(value = "iam:user:read", type = IamStpKit.TYPE_TENANT)
        @GetMapping("/api/tenant/v1/probe")
        java.util.Map<String, Long> probe() {
            return java.util.Map.of("tenantId", TenantContext.requireTenantId());
        }
    }
}
