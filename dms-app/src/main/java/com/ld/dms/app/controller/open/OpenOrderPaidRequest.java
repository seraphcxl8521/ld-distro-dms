package com.ld.dms.app.controller.open;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 开放回调订单支付落单请求：字段对齐 OpenOrderPaidPayload，不接受 channelCode；paidAt 可选。
 */
public record OpenOrderPaidRequest(
        @NotBlank(message = "externalOrderNo 不能为空") String externalOrderNo,
        @Positive(message = "directDistributorId 必须大于 0") long directDistributorId,
        String buyerExternalId,
        @NotNull(message = "isSelfPurchase 不能为空") Boolean isSelfPurchase,
        @PositiveOrZero(message = "totalPaidAmount 不能为负") long totalPaidAmount,
        @PositiveOrZero(message = "freightAmount 不能为负") long freightAmount,
        @NotEmpty(message = "items 不能为空") @Valid List<ItemRequest> items,
        LocalDateTime paidAt) {

    public record ItemRequest(
            @NotBlank(message = "externalItemId 不能为空") String externalItemId,
            String externalSkuId,
            String externalCategoryId,
            @NotBlank(message = "skuName 不能为空") String skuName,
            @Positive(message = "quantity 必须大于 0") int quantity,
            @PositiveOrZero(message = "paidAmount 不能为负") long paidAmount,
            @PositiveOrZero(message = "commissionableAmount 不能为负") Long commissionableAmount) {
    }
}
