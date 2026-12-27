package com.ld.dms.app.security;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.dao.SaTokenDaoDefaultImpl;
import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.spring.SaTokenContextForSpringInJakartaServlet;
import cn.dev33.satoken.stp.StpInterface;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.app.controller.platform.PlatformTenantController;
import com.ld.dms.app.controller.tenant.TenantSettingController;
import com.ld.dms.app.controller.tenant.TenantUserController;
import com.ld.dms.app.web.GlobalExceptionHandler;
import com.ld.dms.app.web.TraceIdFilter;
import com.ld.dms.common.security.PiiCryptoService;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.common.trace.TraceConstants;
import com.ld.dms.tenant.application.DistributorAuthSessionFacadeImpl;
import com.ld.dms.tenant.application.TenantQueryFacadeImpl;
import com.ld.dms.tenant.application.platform.PlatformTenantService;
import com.ld.dms.tenant.application.tenant.TenantSettingService;
import com.ld.dms.tenant.application.tenant.TenantUserService;
import com.ld.dms.tenant.domain.RoleEntity;
import com.ld.dms.tenant.domain.TenantEntity;
import com.ld.dms.tenant.domain.TenantSettingEntity;
import com.ld.dms.tenant.domain.TenantStatus;
import com.ld.dms.tenant.domain.UserRoleEntity;
import com.ld.dms.tenant.infrastructure.cache.TenantCacheService;
import com.ld.dms.tenant.infrastructure.mapper.RoleMapper;
import com.ld.dms.tenant.infrastructure.mapper.TenantMapper;
import com.ld.dms.tenant.infrastructure.mapper.TenantSettingMapper;
import com.ld.dms.tenant.infrastructure.mapper.UserMapper;
import com.ld.dms.tenant.infrastructure.mapper.UserRoleMapper;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import com.ld.dms.tenant.infrastructure.security.PasswordService;
import com.ld.dms.tenant.infrastructure.security.StpInterfaceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * IAM 安全与多租户隔离回归：使用真实拦截器 / Sa-Token 注解鉴权 / 全局异常处理 / TraceIdFilter，
 * 仅对持久层与 Redis 使用内存 stub，覆盖防串租、三通道隔离、租户停用、RBAC、踢下线与追踪契约。
 */
class IamSecurityRegressionTest {

    private static final long TENANT_ID = 10L;
    private static final long ADMIN_USER_ID = 10002L;
    private static final long ADMIN_ROLE_ID = 101L;
    private static final long PLATFORM_ADMIN_ID = 1L;
    private static final long DISTRIBUTOR_ID = 9001L;

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    private final List<Long> observedTenantIds = new ArrayList<>();

    private TenantMapper tenantMapper;
    private TenantSettingMapper tenantSettingMapper;
    private RoleMapper roleMapper;
    private UserRoleMapper userRoleMapper;
    private UserMapper userMapper;
    private TenantEntity tenantA;
    private final Map<Long, String> roleCodesByUserId = new HashMap<>();
    private final Map<Long, String> permissionJsonByUserId = new HashMap<>();
    private final Map<Long, Long> roleIdsByUserId = new HashMap<>();
    private MockMvc mockMvc;
    private final DistributorAuthSessionFacadeImpl distributorAuthSessionFacade = new DistributorAuthSessionFacadeImpl();

    private StpInterface previousStpInterface;
    private SaTokenContext previousSaTokenContext;
    private SaTokenDao previousSaTokenDao;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        previousStpInterface = SaManager.getStpInterface();
        previousSaTokenContext = SaManager.getSaTokenContext();
        previousSaTokenDao = SaManager.getSaTokenDao();
        SaManager.setSaTokenContext(new SaTokenContextForSpringInJakartaServlet());
        SaManager.setSaTokenDao(new SaTokenDaoDefaultImpl());
        IamStpKit.registerToSaManager();

        tenantMapper = mock(TenantMapper.class);
        tenantSettingMapper = mock(TenantSettingMapper.class);
        roleMapper = mock(RoleMapper.class);
        userRoleMapper = mock(UserRoleMapper.class);
        userMapper = mock(UserMapper.class);

        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        Map<String, String> redisStore = new HashMap<>();
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(anyString())).thenAnswer(inv -> redisStore.get(inv.getArgument(0, String.class)));
        doAnswer(inv -> {
            redisStore.put(inv.getArgument(0, String.class), inv.getArgument(1, String.class));
            return null;
        }).when(valueOps).set(anyString(), anyString(), any(Duration.class));
        when(redisTemplate.delete(anyString())).thenAnswer(inv -> redisStore.remove(inv.getArgument(0, String.class)) != null);

        TenantCacheService tenantCacheService = new TenantCacheService(redisTemplate, objectMapper, tenantMapper, tenantSettingMapper);
        TenantQueryFacadeImpl tenantQueryFacade = new TenantQueryFacadeImpl(tenantCacheService);
        PasswordService passwordService = new PasswordService();
        PiiCryptoService piiCryptoService = new PiiCryptoService("test-master-key", "test-hmac-salt");

        PlatformTenantService platformTenantService = new PlatformTenantService(
                tenantMapper, tenantSettingMapper, roleMapper, userMapper, userRoleMapper,
                passwordService, piiCryptoService, objectMapper, tenantCacheService);
        TenantUserService tenantUserService = new TenantUserService(
                userMapper, roleMapper, userRoleMapper, passwordService, piiCryptoService);
        TenantSettingService tenantSettingService = new TenantSettingService(
                tenantQueryFacade, tenantSettingMapper, tenantCacheService);

        SaManager.setStpInterface(new StpInterfaceImpl(roleMapper, userRoleMapper, objectMapper));

        mockMvc = MockMvcBuilders.standaloneSetup(
                        new PlatformTenantController(platformTenantService),
                        new TenantUserController(tenantUserService),
                        new TenantSettingController(tenantSettingService),
                        new DistributorProfileStubController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new TraceIdFilter())
                .addMappedInterceptors(new String[]{"/api/platform/**", "/api/tenant/**", "/api/distributor/**"},
                        new IamChannelInterceptor(tenantQueryFacade), new SaInterceptor())
                .build();

        tenantA = new TenantEntity();
        tenantA.setId(TENANT_ID);
        tenantA.setTenantCode("T10");
        tenantA.setTenantName("Tenant A");
        tenantA.setStatus(TenantStatus.ACTIVE);
        when(tenantMapper.selectOne(any())).thenAnswer(inv -> tenantA);

        when(userMapper.selectCount(any())).thenAnswer(inv -> {
            observedTenantIds.add(TenantContext.requireTenantId());
            return 0L;
        });
        when(tenantSettingMapper.selectOne(any())).thenAnswer(inv -> {
            observedTenantIds.add(TenantContext.requireTenantId());
            TenantSettingEntity entity = new TenantSettingEntity();
            entity.setTenantId(TENANT_ID);
            entity.setAutoApproveDistributor(false);
            entity.setSelfPurchaseCommission(false);
            entity.setSettlementWindowDays(7);
            entity.setMaxCommissionDepth(2);
            entity.setWithdrawMinAmount(0L);
            entity.setWithdrawFeeRateBps(0);
            entity.setWithdrawAutoApproveLimit(0L);
            return entity;
        });
        when(userRoleMapper.selectList(any())).thenAnswer(inv -> {
            Long currentTenantId = TenantContext.getTenantId();
            if (currentTenantId == null) {
                return List.of();
            }
            observedTenantIds.add(currentTenantId);
            if (currentTenantId != TENANT_ID) {
                return List.of();
            }
            return roleIdsByUserId.entrySet().stream().map(entry -> {
                UserRoleEntity binding = new UserRoleEntity();
                binding.setTenantId(TENANT_ID);
                binding.setUserId(entry.getKey());
                binding.setRoleId(entry.getValue());
                return binding;
            }).toList();
        });
        when(roleMapper.selectList(any())).thenAnswer(inv -> {
            Long currentTenantId = TenantContext.getTenantId();
            if (currentTenantId == null) {
                return List.of();
            }
            observedTenantIds.add(currentTenantId);
            if (currentTenantId != TENANT_ID) {
                return List.of();
            }
            return roleIdsByUserId.entrySet().stream().map(entry -> {
                RoleEntity role = new RoleEntity();
                role.setId(entry.getValue());
                role.setTenantId(TENANT_ID);
                role.setRoleCode(roleCodesByUserId.get(entry.getKey()));
                role.setRoleName(roleCodesByUserId.get(entry.getKey()));
                role.setPermissionCodesJson(permissionJsonByUserId.get(entry.getKey()));
                return role;
            }).toList();
        });
        stubTenantRole(ADMIN_USER_ID, ADMIN_ROLE_ID, "TENANT_ADMIN", "[]");
    }

    @AfterEach
    void tearDown() {
        SaManager.setStpInterface(previousStpInterface);
        SaManager.setSaTokenContext(previousSaTokenContext);
        SaManager.setSaTokenDao(previousSaTokenDao);
        TenantContext.clear();
        RequestContextHolder.resetRequestAttributes();
        MDC.remove(TraceConstants.MDC_TRACE_ID);
    }

    @Test
    void forgedTenantHeaderCannotCrossTenantAndContextIsClearedAfterRequest() throws Exception {
        String token = issueTenantToken(ADMIN_USER_ID, TENANT_ID);

        mockMvc.perform(get("/api/tenant/v1/users")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Tenant-Id", "999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        assertThat(TenantContext.getTenantId()).isNull();

        mockMvc.perform(get("/api/tenant/v1/setting")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Tenant-Id", "999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tenantId").value(TENANT_ID));
        assertThat(TenantContext.getTenantId()).isNull();

        assertThat(observedTenantIds).isNotEmpty().containsOnly(TENANT_ID);
    }

    @Test
    void threeChannelsAreStrictlyIsolated() throws Exception {
        String tenantToken = issueTenantToken(ADMIN_USER_ID, TENANT_ID);
        String distributorToken = issueDistributorToken(TENANT_ID, DISTRIBUTOR_ID);
        String platformToken = issuePlatformToken(PLATFORM_ADMIN_ID);

        mockMvc.perform(get("/api/platform/v1/tenants"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
        mockMvc.perform(get("/api/tenant/v1/users"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
        mockMvc.perform(get("/api/distributor/v1/profile"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));

        mockMvc.perform(get("/api/platform/v1/tenants").header("Authorization", "Bearer " + tenantToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
        mockMvc.perform(get("/api/platform/v1/tenants").header("Authorization", "Bearer " + distributorToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
        mockMvc.perform(get("/api/tenant/v1/users").header("Authorization", "Bearer " + distributorToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
        mockMvc.perform(get("/api/tenant/v1/users").header("Authorization", "Bearer " + platformToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void suspendedTenantBlocksExistingTokensImmediatelyAndResumesAfterReactivation() throws Exception {
        String tenantToken = issueTenantToken(ADMIN_USER_ID, TENANT_ID);
        String distributorToken = issueDistributorToken(TENANT_ID, DISTRIBUTOR_ID);
        String platformToken = issuePlatformToken(PLATFORM_ADMIN_ID);

        mockMvc.perform(get("/api/tenant/v1/users").header("Authorization", "Bearer " + tenantToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/distributor/v1/profile").header("Authorization", "Bearer " + distributorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(TENANT_ID));

        updateTenantStatus(platformToken, "SUSPENDED");

        mockMvc.perform(get("/api/tenant/v1/users").header("Authorization", "Bearer " + tenantToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40302));
        mockMvc.perform(get("/api/distributor/v1/profile").header("Authorization", "Bearer " + distributorToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40302));
        assertThat(TenantContext.getTenantId()).isNull();

        updateTenantStatus(platformToken, "ACTIVE");

        mockMvc.perform(get("/api/tenant/v1/users").header("Authorization", "Bearer " + tenantToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/distributor/v1/profile").header("Authorization", "Bearer " + distributorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(TENANT_ID));
    }

    @Test
    void rbacPermissionCheckEnforcesReadWriteAndPiiDecrypt() throws Exception {
        long readerUserId = 10003L;
        roleIdsByUserId.clear();
        roleCodesByUserId.clear();
        permissionJsonByUserId.clear();
        stubTenantRole(readerUserId, 201L, "READER", "[\"iam:user:read\"]");
        String readerToken = issueTenantToken(readerUserId, TENANT_ID);

        mockMvc.perform(get("/api/tenant/v1/users").header("Authorization", "Bearer " + readerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(post("/api/tenant/v1/users")
                        .header("Authorization", "Bearer " + readerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"new_user\",\"password\":\"pass-1\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));

        mockMvc.perform(get("/api/tenant/v1/users/1/mobile")
                        .header("Authorization", "Bearer " + readerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    void kickoutInvalidatesExistingTenantAndDistributorTokens() throws Exception {
        String tenantToken = issueTenantToken(ADMIN_USER_ID, TENANT_ID);
        String distributorToken = issueDistributorToken(TENANT_ID, DISTRIBUTOR_ID);

        mockMvc.perform(get("/api/tenant/v1/users").header("Authorization", "Bearer " + tenantToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/distributor/v1/profile").header("Authorization", "Bearer " + distributorToken))
                .andExpect(status().isOk());

        IamStpKit.TENANT.kickout(ADMIN_USER_ID);
        distributorAuthSessionFacade.kickout(DISTRIBUTOR_ID);

        mockMvc.perform(get("/api/tenant/v1/users").header("Authorization", "Bearer " + tenantToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
        mockMvc.perform(get("/api/distributor/v1/profile").header("Authorization", "Bearer " + distributorToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    @Test
    void invalidPageSizeReturnsBadRequestWithMatchingTraceIdHeaderAndBody() throws Exception {
        String tenantToken = issueTenantToken(ADMIN_USER_ID, TENANT_ID);

        MvcResult result = mockMvc.perform(get("/api/tenant/v1/users")
                        .param("pageSize", "101")
                        .header("Authorization", "Bearer " + tenantToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40000))
                .andReturn();

        String headerTraceId = result.getResponse().getHeader(TraceConstants.TRACE_ID_HEADER);
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        String bodyTraceId = body.path("traceId").asText();
        assertThat(headerTraceId).isNotBlank();
        assertThat(bodyTraceId).isNotBlank().isEqualTo(headerTraceId);
        assertThat(TenantContext.getTenantId()).isNull();
    }

    private void updateTenantStatus(String platformToken, String status) throws Exception {
        mockMvc.perform(patch("/api/platform/v1/tenants/" + TENANT_ID + "/status")
                        .header("Authorization", "Bearer " + platformToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"" + status + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(status));
    }

    private void stubTenantRole(long userId, long roleId, String roleCode, String permissionCodesJson) {
        roleIdsByUserId.put(userId, roleId);
        roleCodesByUserId.put(userId, roleCode);
        permissionJsonByUserId.put(userId, permissionCodesJson);
    }

    private static String issueTenantToken(long userId, long tenantId) {
        return withServletContext(() -> {
            IamStpKit.TENANT.login(userId);
            IamStpKit.TENANT.getTokenSession().set(IamStpKit.SESSION_TENANT_ID, tenantId);
            return IamStpKit.TENANT.getTokenValue();
        });
    }

    private String issueDistributorToken(long tenantId, long distributorId) {
        return withServletContext(() -> distributorAuthSessionFacade.issueToken(tenantId, distributorId));
    }

    private static String issuePlatformToken(long adminId) {
        return withServletContext(() -> {
            IamStpKit.PLATFORM.login(adminId);
            return IamStpKit.PLATFORM.getTokenValue();
        });
    }

    private static <T> T withServletContext(Supplier<T> action) {
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest(), new MockHttpServletResponse()));
        try {
            return action.get();
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }

    @RestController
    static class DistributorProfileStubController {
        @GetMapping("/api/distributor/v1/profile")
        Map<String, Long> profile() {
            return Map.of("tenantId", TenantContext.requireTenantId());
        }
    }
}
