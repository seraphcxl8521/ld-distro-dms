package com.ld.dms.app.controller.platform;

import com.ld.dms.tenant.domain.UserStatus;
import jakarta.validation.constraints.NotNull;

/**
 * 平台管理员启停请求。
 */
public record UpdateAdminStatusRequest(@NotNull(message = "账号状态不能为空") UserStatus status) {
}
