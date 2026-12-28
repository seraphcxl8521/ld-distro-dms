package com.ld.dms.settlement.domain;

/**
 * 提现收款结构化信息（明文仅用于加解密往返，不对外返回）。
 */
public record PayeeInfo(
        String openId,
        String account,
        String bankName,
        String cardNo,
        String realName,
        String accountName) {
}
