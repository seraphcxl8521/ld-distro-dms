package com.ld.dms.tenant.application.platform;

import com.ld.dms.tenant.api.TenantSettingSnapshot;

/**
 * 开通租户命令：initialSetting 为空时使用默认配置；非空时整组覆盖并校验（其中 tenantId 字段忽略）。
 */
public record CreateTenantCommand(String tenantCode,
                                  String tenantName,
                                  String contactName,
                                  String contactPhone,
                                  String adminUsername,
                                  String adminPassword,
                                  String adminMobile,
                                  TenantSettingSnapshot initialSetting) {
}
