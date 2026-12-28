package com.ld.dms.commission.application.rule;

/**
 * 生效分润规则缓存失效端口：规则或覆盖写入事务提交后回调，由缓存实现负责删除租户缓存。
 */
public interface ActiveRuleCacheInvalidator {

    void evictAfterCommit(long tenantId);
}
