package com.ld.dms.distributor.application.portal;

/**
 * 分销商移动端修改密码命令：需校验原密码，新密码须符合 PasswordPolicy。
 */
public record DistributorChangePasswordCommand(String oldPassword, String newPassword) {
}
