package com.ld.dms.app.controller.platform;

import com.ld.dms.tenant.application.platform.CreateTenantCommand;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * 开通租户请求：initialSetting 为空时由服务层使用默认配置。
 */
public record CreateTenantRequest(
        @NotBlank(message = "租户编码不能为空") String tenantCode,
        @NotBlank(message = "租户名称不能为空") String tenantName,
        String contactName,
        @Pattern(regexp = "^$|^1\\d{10}$", message = "联系人手机号格式不正确") String contactPhone,
        @NotBlank(message = "管理员用户名不能为空") String adminUsername,
        @NotBlank(message = "管理员密码不能为空") String adminPassword,
        @Pattern(regexp = "^$|^1\\d{10}$", message = "管理员手机号格式不正确") String adminMobile,
        @Valid TenantSettingRequest initialSetting) {

    public CreateTenantCommand toCommand() {
        return new CreateTenantCommand(tenantCode, tenantName, contactName, contactPhone,
                adminUsername, adminPassword, adminMobile,
                initialSetting == null ? null : initialSetting.toSnapshot());
    }
}
