package com.ld.dms.app.controller.open;

import com.ld.dms.order.domain.ReverseType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 开放回调逆向申请/退款请求：字段对齐 OpenReverseActionPayload，不接受 channelCode；appliedAt、refundedAt 可选。
 */
public record OpenReverseActionRequest(
        @NotBlank(message = "externalOrderNo 不能为空") String externalOrderNo,
        @NotBlank(message = "externalReverseNo 不能为空") String externalReverseNo,
        @NotNull(message = "reverseType 不能为空") ReverseType reverseType,
        @Positive(message = "refundAmount 必须大于 0") long refundAmount,
        @Valid List<ReverseItemRequest> items,
        LocalDateTime appliedAt,
        LocalDateTime refundedAt) {

    public record ReverseItemRequest(
            String externalItemId,
            @Positive(message = "orderItemId 必须大于 0") Long orderItemId,
            @Positive(message = "refundAmount 必须大于 0") long refundAmount,
            @PositiveOrZero(message = "refundQuantity 不能为负") int refundQuantity) {
    }
}
