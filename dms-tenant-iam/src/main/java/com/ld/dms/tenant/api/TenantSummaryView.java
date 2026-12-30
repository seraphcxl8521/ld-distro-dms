package com.ld.dms.tenant.api;

/**
 * 租户实时摘要：供外部 Agent 鉴权与双通道身份解析校验租户活跃状态。
 */
public record TenantSummaryView(long tenantId, String tenantCode, String tenantName, boolean active) {
}
