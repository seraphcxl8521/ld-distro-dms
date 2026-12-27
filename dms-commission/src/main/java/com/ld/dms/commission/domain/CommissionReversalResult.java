package com.ld.dms.commission.domain;

import com.ld.dms.common.money.Money;

import java.util.List;

/**
 * 逆向冲正结果：订单行退款分摊列表与分润冲正明细列表，列表均不可变。
 */
public record CommissionReversalResult(List<ItemRefundAllocation> allocations, List<ReversalLine> reversals) {

    public CommissionReversalResult {
        allocations = allocations == null ? List.of() : List.copyOf(allocations);
        reversals = reversals == null ? List.of() : List.copyOf(reversals);
    }

    public Money totalReversal() {
        Money total = Money.ZERO;
        for (ReversalLine line : reversals) {
            total = total.plus(line.reversalAmount());
        }
        return total;
    }
}
