package com.ld.dms.app.controller.tenant;

import com.ld.dms.tenant.domain.UserStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateUserStatusRequest(@NotNull(message = "账号状态不能为空") UserStatus status) {
}
