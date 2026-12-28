package com.ld.dms.app.controller.open;

import jakarta.validation.constraints.NotBlank;

/**
 * 开放回调履约推进请求：供 shipped / received / completed 复用。
 */
public record OpenOrderFulfillmentRequest(
        @NotBlank(message = "externalOrderNo 不能为空") String externalOrderNo) {
}
