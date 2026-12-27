package com.ld.dms.commission.domain;

import com.ld.dms.common.money.Money;

import java.util.List;
import java.util.Objects;

/**
 * 订单行算佣输入：订单行基数/数量/外部 SKU 与类目、自购标记、归因快照链与租户配置。
 */
public record OrderItemCommissionInput(long orderId,
                                       long orderItemId,
                                       String externalSkuId,
                                       String externalCategoryId,
                                       int quantity,
                                       Money commissionableAmount,
                                       boolean selfPurchase,
                                       List<AttributionChainNode> attributionChain,
                                       TenantCommissionPolicy policy) {

    public OrderItemCommissionInput {
        Objects.requireNonNull(commissionableAmount, "commissionableAmount");
        Objects.requireNonNull(policy, "policy");
        attributionChain = attributionChain == null ? List.of() : List.copyOf(attributionChain);
    }
}
