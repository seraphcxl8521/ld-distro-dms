package com.ld.dms.tenant.application.platform;

/**
 * 更新租户基础信息命令：tenantCode 创建后不可修改，故意不在命令中暴露。
 */
public record UpdateTenantCommand(String tenantName, String contactName, String contactPhone) {
}
