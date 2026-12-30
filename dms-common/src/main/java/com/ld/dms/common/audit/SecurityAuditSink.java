package com.ld.dms.common.audit;

/**
 * 安全审计事件持久化出口：由装配层注册实现（如写入操作日志表），默认不启用。
 */
@FunctionalInterface
public interface SecurityAuditSink {

    void accept(SecurityAuditEvent event);
}
