package com.ld.dms.app.controller.platform;

import jakarta.validation.constraints.NotBlank;

/**
 * 平台重置租户管理员密码请求。
 */
public record ResetPasswordRequest(@NotBlank(message = "新密码不能为空") String newPassword) {
}
