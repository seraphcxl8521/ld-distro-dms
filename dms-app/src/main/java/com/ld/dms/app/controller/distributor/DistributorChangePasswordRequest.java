package com.ld.dms.app.controller.distributor;

import jakarta.validation.constraints.NotBlank;

public record DistributorChangePasswordRequest(
        @NotBlank(message = "原密码不能为空") String oldPassword,
        @NotBlank(message = "新密码不能为空") String newPassword) {
}
