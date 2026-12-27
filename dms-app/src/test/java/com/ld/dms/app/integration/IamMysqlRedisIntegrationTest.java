package com.ld.dms.app.integration;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.application.platform.CreateTenantCommand;
import com.ld.dms.tenant.application.platform.PlatformTenantService;
import com.ld.dms.tenant.application.platform.TenantProvisionResult;
import com.ld.dms.tenant.application.tenant.TenantAuthService;
import com.ld.dms.tenant.application.tenant.TenantUserService;
import com.ld.dms.tenant.domain.TenantStatus;
import com.ld.dms.tenant.domain.UserEntity;
import com.ld.dms.tenant.infrastructure.mapper.UserMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * IAM 模块真实 MySQL 8.0 + Redis 端到端集成测试。
 * 验证 Spring 容器完整装配、租户上下文 Fail-Closed、平台原子开通租户、
 * 跨租户隔离与停用后的 Redis 缓存即时失效。
 */
@Tag("integration")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class IamMysqlRedisIntegrationTest {

    private static final long OPERATOR_ID = 1L;
    private static final String CLIENT_IP = "127.0.0.1";

    @Autowired
    private PlatformTenantService platformTenantService;

    @Autowired
    private TenantAuthService tenantAuthService;

    @Autowired
    private TenantUserService tenantUserService;

    @Autowired
    private TenantQueryFacade tenantQueryFacade;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<Long> createdTenantIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        TenantContext.clear();
        for (Long tenantId : createdTenantIds) {
            jdbcTemplate.update("DELETE FROM tnt_user_role WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM tnt_user WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM tnt_role WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM tnt_tenant_setting WHERE tenant_id = ?", tenantId);
            jdbcTemplate.update("DELETE FROM tnt_tenant WHERE id = ?", tenantId);
        }
        createdTenantIds.clear();
    }

    @Test
    void iamBeansAreWiredAndTenantContextIsFailClosed() {
        assertThat(platformTenantService).isNotNull();
        assertThat(tenantAuthService).isNotNull();
        assertThat(tenantUserService).isNotNull();
        assertThat(tenantQueryFacade).isNotNull();
        assertThat(userMapper).isNotNull();
        assertThat(restTemplate).isNotNull();

        Throwable thrown = catchThrowable(() -> userMapper.selectList(null));
        assertThat(hasIllegalStateCause(thrown))
                .as("tenant 拦截器在未绑定 TenantContext 时必须 Fail-Closed")
                .isTrue();
    }

    @Test
    void provisionTenantsIsolatesCrossTenantQueriesAndSuspensionTakesEffectImmediately() {
        String suffix = System.currentTimeMillis() + "_" + System.nanoTime();
        String codeA = "IT_A_" + suffix;
        String codeB = "IT_B_" + suffix;
        String adminA = "admin_a_" + suffix;
        String adminB = "admin_b_" + suffix;

        TenantProvisionResult tenantA = platformTenantService.createTenant(new CreateTenantCommand(
                codeA, "集成测试租户A", null, null, adminA, "InitPwd#A1", null, null),
                OPERATOR_ID, CLIENT_IP);
        createdTenantIds.add(tenantA.tenantId());
        TenantProvisionResult tenantB = platformTenantService.createTenant(new CreateTenantCommand(
                codeB, "集成测试租户B", null, null, adminB, "InitPwd#B1", null, null),
                OPERATOR_ID, CLIENT_IP);
        createdTenantIds.add(tenantB.tenantId());

        assertThat(tenantA.tenantId()).isNotEqualTo(tenantB.tenantId());

        String usernameB = tenantB.adminUsername();
        List<UserEntity> inTenantB = TenantContext.runInTenant(tenantB.tenantId(), () ->
                userMapper.selectList(new QueryWrapper<UserEntity>().eq("username", usernameB)));
        assertThat(inTenantB).hasSize(1);

        List<UserEntity> crossTenant = TenantContext.runInTenant(tenantA.tenantId(), () ->
                userMapper.selectList(new QueryWrapper<UserEntity>().eq("username", usernameB)));
        assertThat(crossTenant).isEmpty();
        assertThat(TenantContext.getTenantId()).isNull();

        assertThat(tenantQueryFacade.isTenantActive(tenantA.tenantId())).isTrue();

        platformTenantService.updateTenantStatus(tenantA.tenantId(), TenantStatus.SUSPENDED,
                OPERATOR_ID, CLIENT_IP);
        assertThat(tenantQueryFacade.isTenantActive(tenantA.tenantId())).isFalse();

        platformTenantService.updateTenantStatus(tenantA.tenantId(), TenantStatus.ACTIVE,
                OPERATOR_ID, CLIENT_IP);
        assertThat(tenantQueryFacade.isTenantActive(tenantA.tenantId())).isTrue();
    }

    private static boolean hasIllegalStateCause(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof IllegalStateException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}
