package com.ld.dms.app.controller.platform;

import com.ld.dms.tenant.domain.TenantStatus;
import jakarta.validation.constraints.NotNull;

/**
 * 租户启停请求。
 */
public record UpdateTenantStatusRequest(@NotNull(message = "租户状态不能为空") TenantStatus status) {
}
