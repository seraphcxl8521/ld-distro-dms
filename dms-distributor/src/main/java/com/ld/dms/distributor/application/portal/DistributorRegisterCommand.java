package com.ld.dms.distributor.application.portal;

/**
 * 分销商移动端注册入驻命令：mobile、password 为明文由服务端加密与哈希后落库，inviteCode 可空表示挂根。
 */
public record DistributorRegisterCommand(String tenantCode,
                                         String mobile,
                                         String password,
                                         String nickname,
                                         String inviteCode) {
}
