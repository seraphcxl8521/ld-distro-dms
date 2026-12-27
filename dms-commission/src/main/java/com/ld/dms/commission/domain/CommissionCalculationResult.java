package com.ld.dms.commission.domain;

import com.ld.dms.common.money.Money;

import java.util.List;

/**
 * 正向算佣结果：仅包含金额 > 0 分的分润明细，列表不可变。
 */
public record CommissionCalculationResult(List<CommissionLine> lines) {

    public CommissionCalculationResult {
        lines = lines == null ? List.of() : List.copyOf(lines);
    }

    public Money totalCommission() {
        Money total = Money.ZERO;
        for (CommissionLine line : lines) {
            total = total.plus(line.commissionAmount());
        }
        return total;
    }
}
