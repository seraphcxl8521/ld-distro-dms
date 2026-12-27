package com.ld.dms.app.controller.platform;

import com.ld.dms.tenant.application.platform.UpdateTenantCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * 更新租户基础信息请求：tenantCode 不可修改。
 */
public record UpdateTenantRequest(
        @NotBlank(message = "租户名称不能为空") String tenantName,
        String contactName,
        @Pattern(regexp = "^$|^1\\d{10}$", message = "联系人手机号格式不正确") String contactPhone) {

    public UpdateTenantCommand toCommand() {
        return new UpdateTenantCommand(tenantName, contactName, contactPhone);
    }
}
