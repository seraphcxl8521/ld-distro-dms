package com.ld.dms.tenant.infrastructure.security;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.config.SaTokenConfig;
import cn.dev33.satoken.context.SaTokenContextForThreadLocalStaff;
import cn.dev33.satoken.context.mock.SaRequestForMock;
import cn.dev33.satoken.context.mock.SaResponseForMock;
import cn.dev33.satoken.context.mock.SaStorageForMock;
import cn.dev33.satoken.context.model.SaTokenContextModelBox;
import cn.dev33.satoken.stp.StpLogic;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

class IamStpKitTest {

    @AfterEach
    void tearDown() {
        SaTokenContextForThreadLocalStaff.clearModelBox();
    }

    @Test
    void threeChannelsUseIsolatedLogicAndExpectedConfig() {
        assertThat(IamStpKit.PLATFORM.getLoginType()).isEqualTo("platform");
        assertThat(IamStpKit.TENANT.getLoginType()).isEqualTo("tenant");
        assertThat(IamStpKit.DISTRIBUTOR.getLoginType()).isEqualTo("distributor");

        assertConfig(IamStpKit.PLATFORM, 86400L, 7200L);
        assertConfig(IamStpKit.TENANT, 86400L, 7200L);
        assertConfig(IamStpKit.DISTRIBUTOR, 604800L, 259200L);
    }

    @Test
    void registerToSaManagerPublishesAllChannels() {
        IamStpKit.registerToSaManager();

        assertThat(SaManager.getStpLogic(IamStpKit.TYPE_PLATFORM, false)).isSameAs(IamStpKit.PLATFORM);
        assertThat(SaManager.getStpLogic(IamStpKit.TYPE_TENANT, false)).isSameAs(IamStpKit.TENANT);
        assertThat(SaManager.getStpLogic(IamStpKit.TYPE_DISTRIBUTOR, false)).isSameAs(IamStpKit.DISTRIBUTOR);
    }

    @Test
    void getTenantIdFromTokenSessionReturnsBoundTenantId() {
        String token = withContext(null, () -> {
            IamStpKit.DISTRIBUTOR.login(9001L);
            IamStpKit.DISTRIBUTOR.getTokenSession().set(IamStpKit.SESSION_TENANT_ID, 42L);
            return IamStpKit.DISTRIBUTOR.getTokenValue();
        });

        Long tenantId = withContext("Bearer " + token, () ->
                IamStpKit.getTenantIdFromTokenSession(IamStpKit.DISTRIBUTOR));

        assertThat(tenantId).isEqualTo(42L);
    }

    @Test
    void getTenantIdFromTokenSessionReturnsNullWithoutTokenOrSession() {
        assertThat(withContext(null, () -> IamStpKit.getTenantIdFromTokenSession(IamStpKit.TENANT))).isNull();
        assertThat(withContext("Bearer unknown-token", () -> IamStpKit.getTenantIdFromTokenSession(IamStpKit.TENANT)))
                .isNull();
    }

    private static <T> T withContext(String bearerToken, Supplier<T> action) {
        SaRequestForMock request = new SaRequestForMock();
        if (bearerToken != null) {
            request.headerMap.put("Authorization", bearerToken);
        }
        SaTokenContextForThreadLocalStaff.setModelBox(
                request, new SaResponseForMock(), new SaStorageForMock());
        try {
            return action.get();
        } finally {
            SaTokenContextForThreadLocalStaff.clearModelBox();
        }
    }

    private static void assertConfig(StpLogic logic, long timeout, long activeTimeout) {
        SaTokenConfig config = logic.getConfig();
        assertThat(config).isNotNull();
        assertThat(config.getTimeout()).isEqualTo(timeout);
        assertThat(config.getActiveTimeout()).isEqualTo(activeTimeout);
        assertThat(config.getIsConcurrent()).isTrue();
        assertThat(config.getIsShare()).isFalse();
        assertThat(config.getTokenName()).isEqualTo("Authorization");
        assertThat(config.getTokenPrefix()).isEqualTo("Bearer");
        assertThat(config.getIsReadCookie()).isFalse();
        assertThat(config.getIsReadBody()).isFalse();
        assertThat(config.getIsPrint()).isFalse();
    }
}
