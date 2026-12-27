package com.ld.dms.app.controller.platform;

import jakarta.validation.constraints.NotBlank;

/**
 * 平台端修改当前账号密码请求。
 */
public record ChangePasswordRequest(@NotBlank(message = "原密码不能为空") String oldPassword,
                                    @NotBlank(message = "新密码不能为空") String newPassword) {
}
