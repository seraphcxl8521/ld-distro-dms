package com.ld.dms.integration.application.open;

import java.util.List;

/**
 * 开放回调订单支付落单入参：不含 channelCode，渠道编码强制取自验签上下文。
 */
public record OpenOrderPaidPayload(
        String externalOrderNo,
        long directDistributorId,
        String buyerExternalId,
        Boolean isSelfPurchase,
        long totalPaidAmount,
        long freightAmount,
        List<ItemPayload> items) {

    public record ItemPayload(
            String externalItemId,
            String externalSkuId,
            String externalCategoryId,
            String skuName,
            int quantity,
            long paidAmount,
            Long commissionableAmount) {
    }
}
