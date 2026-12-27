package com.ld.dms.tenant.api;

import com.ld.dms.tenant.domain.TenantStatus;

/**
 * 租户摘要：供平台端列表与跨模块只读查询使用。
 */
public record TenantSummary(long id, String tenantCode, String tenantName, TenantStatus status) {
}
