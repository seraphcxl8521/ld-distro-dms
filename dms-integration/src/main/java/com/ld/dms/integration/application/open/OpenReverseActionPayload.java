package com.ld.dms.integration.application.open;

import com.ld.dms.order.domain.ReverseType;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 开放回调逆向申请/退款入参：供 apply / refund 复用，渠道编码强制取自验签上下文；时间字段为空时由订单域回退当前时间。
 */
public record OpenReverseActionPayload(
        String externalOrderNo,
        String externalReverseNo,
        ReverseType reverseType,
        long refundAmount,
        List<ReverseItemPayload> items,
        LocalDateTime appliedAt,
        LocalDateTime refundedAt) {

    public record ReverseItemPayload(
            String externalItemId,
            Long orderItemId,
            long refundAmount,
            int refundQuantity) {
    }
}
