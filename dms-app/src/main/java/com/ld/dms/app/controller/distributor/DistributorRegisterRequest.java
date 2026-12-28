package com.ld.dms.app.controller.distributor;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DistributorRegisterRequest(
        @NotBlank(message = "租户编码不能为空") String tenantCode,
        @NotBlank(message = "手机号不能为空") String mobile,
        @NotBlank(message = "密码不能为空") String password,
        @Size(max = 64, message = "昵称长度不能超过 64 个字符") String nickname,
        String inviteCode) {
}
