package com.ld.dms.tenant.application;

import com.ld.dms.tenant.api.LoginAttemptFacade;
import com.ld.dms.tenant.infrastructure.security.LoginAttemptService;
import org.springframework.stereotype.Service;

/**
 * 登录防爆破 Facade 实现：委托 LoginAttemptService，避免 dms-common 引入 Redis 依赖。
 */
@Service
public class LoginAttemptFacadeImpl implements LoginAttemptFacade {

    private final LoginAttemptService loginAttemptService;

    public LoginAttemptFacadeImpl(LoginAttemptService loginAttemptService) {
        this.loginAttemptService = loginAttemptService;
    }

    @Override
    public void checkNotLocked(String channel, long tenantId, String key) {
        loginAttemptService.checkNotLocked(channel, tenantId, key);
    }

    @Override
    public void recordFailure(String channel, long tenantId, String key) {
        loginAttemptService.recordFailure(channel, tenantId, key);
    }

    @Override
    public void clearFailures(String channel, long tenantId, String key) {
        loginAttemptService.clearFailures(channel, tenantId, key);
    }
}
