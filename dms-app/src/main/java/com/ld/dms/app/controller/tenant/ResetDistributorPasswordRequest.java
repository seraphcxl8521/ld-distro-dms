package com.ld.dms.app.controller.tenant;

import jakarta.validation.constraints.NotBlank;

public record ResetDistributorPasswordRequest(@NotBlank(message = "新密码不能为空") String newPassword) {
}
