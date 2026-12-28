package com.ld.dms.commission.application.rule;

import com.ld.dms.commission.domain.AttributionChainNode;

import java.util.List;

/**
 * 纯内存试算输入：订单行商品标识、数量、分润基数、自购标记与模拟归因链。
 */
public record SimulateCommissionCommand(String externalSkuId,
                                        String externalCategoryId,
                                        int quantity,
                                        long commissionableAmountCents,
                                        boolean selfPurchase,
                                        List<AttributionChainNode> attributionChain) {

    public SimulateCommissionCommand {
        attributionChain = attributionChain == null ? List.of() : List.copyOf(attributionChain);
    }
}
