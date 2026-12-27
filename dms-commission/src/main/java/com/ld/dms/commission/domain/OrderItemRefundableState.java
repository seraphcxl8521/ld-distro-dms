package com.ld.dms.commission.domain;

import com.ld.dms.common.money.Money;

/**
 * 订单行可退状态：分润基数与累计已退金额。
 */
public record OrderItemRefundableState(long orderItemId, Money commissionableAmount, Money alreadyRefundedAmount) {

    public Money remainingRefundable() {
        return commissionableAmount.minus(alreadyRefundedAmount);
    }
}
