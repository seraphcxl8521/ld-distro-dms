package com.ld.dms.integration.application.open;

/**
 * 开放回调逆向关闭入参。
 */
public record OpenReverseClosePayload(String externalOrderNo, String externalReverseNo) {
}
