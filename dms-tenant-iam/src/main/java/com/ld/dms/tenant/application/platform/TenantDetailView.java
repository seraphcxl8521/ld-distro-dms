package com.ld.dms.tenant.application.platform;

import com.ld.dms.tenant.domain.TenantStatus;

import java.time.LocalDateTime;

/**
 * 平台端租户详情视图：联系人手机号仅返回脱敏值。
 */
public record TenantDetailView(long id,
                               String tenantCode,
                               String tenantName,
                               TenantStatus status,
                               String contactName,
                               String contactPhoneMasked,
                               LocalDateTime createdAt,
                               LocalDateTime updatedAt) {
}
