package com.ld.dms.integration.application.open;

import java.time.LocalDateTime;

/**
 * 开放回调逆向关闭入参：closedAt 为空时由订单域回退当前时间。
 */
public record OpenReverseClosePayload(String externalOrderNo,
                                      String externalReverseNo,
                                      LocalDateTime closedAt) {
}
