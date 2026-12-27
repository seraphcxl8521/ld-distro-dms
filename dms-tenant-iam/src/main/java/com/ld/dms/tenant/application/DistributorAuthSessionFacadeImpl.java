package com.ld.dms.tenant.application;

import com.ld.dms.tenant.api.DistributorAuthSessionFacade;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import org.springframework.stereotype.Service;

/**
 * 分销商认证会话 Facade 实现：使用 distributor 通道独立 StpLogic 签发与踢出会话，
 * 并在 Token-Session 强绑定 tenantId。
 */
@Service
public class DistributorAuthSessionFacadeImpl implements DistributorAuthSessionFacade {

    @Override
    public String issueToken(long tenantId, long distributorId) {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be > 0");
        }
        IamStpKit.DISTRIBUTOR.login(distributorId);
        IamStpKit.DISTRIBUTOR.getTokenSession().set(IamStpKit.SESSION_TENANT_ID, tenantId);
        return IamStpKit.DISTRIBUTOR.getTokenValue();
    }

    @Override
    public void kickout(long distributorId) {
        IamStpKit.DISTRIBUTOR.kickout(distributorId);
    }

    @Override
    public boolean isLoggedIn(long distributorId) {
        return IamStpKit.DISTRIBUTOR.isLogin(distributorId);
    }
}
