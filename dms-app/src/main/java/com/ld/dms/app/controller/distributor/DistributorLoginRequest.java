package com.ld.dms.app.controller.distributor;

import jakarta.validation.constraints.NotBlank;

public record DistributorLoginRequest(
        @NotBlank(message = "租户编码不能为空") String tenantCode,
        @NotBlank(message = "手机号不能为空") String mobile,
        @NotBlank(message = "密码不能为空") String password) {
}
