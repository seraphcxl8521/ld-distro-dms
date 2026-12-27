package com.ld.dms.tenant.api;

/**
 * 分销商认证会话对外 Facade：供 dms-distributor 登录校验通过后签发 Token，冻结/清退时立即踢下线。
 */
public interface DistributorAuthSessionFacade {

    String issueToken(long tenantId, long distributorId);

    void kickout(long distributorId);

    boolean isLoggedIn(long distributorId);
}
