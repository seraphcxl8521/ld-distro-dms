package com.ld.dms.tenant.api;

/**
 * 登录防爆破对外 Facade：供其他通道复用统一失败计数与锁定口径。
 */
public interface LoginAttemptFacade {

    void checkNotLocked(String channel, long tenantId, String key);

    void recordFailure(String channel, long tenantId, String key);

    void clearFailures(String channel, long tenantId, String key);
}
