package com.ld.dms.tenant.application;

import cn.dev33.satoken.context.SaTokenContextForThreadLocalStaff;
import cn.dev33.satoken.context.mock.SaRequestForMock;
import cn.dev33.satoken.context.mock.SaResponseForMock;
import cn.dev33.satoken.context.mock.SaStorageForMock;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DistributorAuthSessionFacadeImplTest {

    private final DistributorAuthSessionFacadeImpl facade = new DistributorAuthSessionFacadeImpl();

    @AfterEach
    void tearDown() {
        SaTokenContextForThreadLocalStaff.clearModelBox();
    }

    @Test
    void issueTokenBindsTenantIdIntoDistributorTokenSessionAndKickoutInvalidatesLogin() {
        SaTokenContextForThreadLocalStaff.setModelBox(
                new SaRequestForMock(), new SaResponseForMock(), new SaStorageForMock());

        String token = facade.issueToken(42L, 9001L);

        assertThat(token).isNotBlank();
        assertThat(facade.isLoggedIn(9001L)).isTrue();
        assertThat(IamStpKit.DISTRIBUTOR.getTokenSessionByToken(token, false).get(IamStpKit.SESSION_TENANT_ID))
                .isEqualTo(42L);
        assertThat(IamStpKit.PLATFORM.isLogin(9001L)).isFalse();
        assertThat(IamStpKit.TENANT.isLogin(9001L)).isFalse();

        facade.kickout(9001L);

        assertThat(facade.isLoggedIn(9001L)).isFalse();
        assertThat(facade.isLoggedIn(123456L)).isFalse();
    }

    @Test
    void issueTokenRejectsNonPositiveTenantId() {
        assertThatThrownBy(() -> facade.issueToken(0L, 9001L))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> facade.issueToken(-1L, 9001L))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
