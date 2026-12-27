package com.ld.dms.distributor.application.portal;

/**
 * 分销商移动端登录命令：tenantCode 定位租户，mobile + password 为登录凭证。
 */
public record DistributorLoginCommand(String tenantCode, String mobile, String password) {
}
