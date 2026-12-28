package com.ld.dms.commission.application.event;

import java.util.Optional;

/**
 * 租户生效默认规则提供者：默认实现直查数据库，后续可被 Redis 缓存实现覆盖。
 */
public interface ActiveRuleProvider {

    Optional<ActiveRuleSnapshot> getActiveDefaultRule(long tenantId);
}
