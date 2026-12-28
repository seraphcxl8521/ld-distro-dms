package com.ld.dms.integration.application.open;

import java.time.LocalDateTime;

/**
 * 开放回调履约推进入参：供 shipped / received / completed 复用，时间字段为空时由订单域回退当前时间。
 */
public record OpenOrderFulfillmentPayload(String externalOrderNo,
                                          LocalDateTime shippedAt,
                                          LocalDateTime receivedAt) {
}
