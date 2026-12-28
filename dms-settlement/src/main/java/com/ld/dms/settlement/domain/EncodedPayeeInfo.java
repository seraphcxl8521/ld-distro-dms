package com.ld.dms.settlement.domain;

/**
 * 加密与脱敏后的收款信息。
 */
public record EncodedPayeeInfo(String encrypted, String masked) {
}
