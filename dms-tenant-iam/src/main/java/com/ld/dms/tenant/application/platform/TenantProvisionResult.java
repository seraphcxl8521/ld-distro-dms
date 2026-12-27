package com.ld.dms.tenant.application.platform;

/**
 * 租户原子开通结果：包含新租户与初始管理员账号标识。
 */
public record TenantProvisionResult(long tenantId,
                                    String tenantCode,
                                    String tenantName,
                                    long adminUserId,
                                    String adminUsername) {
}
