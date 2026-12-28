package com.ld.dms.integration.application.open;

/**
 * 开放回调履约推进入参：供 shipped / received / completed 复用。
 */
public record OpenOrderFulfillmentPayload(String externalOrderNo) {
}
