package com.ld.dms.integration.api;

/**
 * 打款通道返回状态：明确成功、处理中、明确失败。
 */
public enum PayoutGatewayStatus {
    SUCCESS,
    PENDING,
    FAILED
}
