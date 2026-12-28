package com.ld.dms.distributor.domain;

/**
 * 等级晋升规则：未配置或 <= 0 的阈值视为不限制；全部阈值都未配置时不触发自动晋升。
 */
public record UpgradeRule(
        MatchMode matchMode,
        Long minSettledSalesAmount,
        Integer minSettledOrderCount,
        Integer minDirectActiveCount) {

    public enum MatchMode {
        ALL, ANY
    }

    public UpgradeRule {
        if (matchMode == null) {
            matchMode = MatchMode.ALL;
        }
    }

    public static UpgradeRule empty() {
        return new UpgradeRule(MatchMode.ALL, null, null, null);
    }

    public boolean matches(long settledSalesAmount, int settledOrderCount, int directActiveCount) {
        boolean hasSales = minSettledSalesAmount != null && minSettledSalesAmount > 0;
        boolean hasOrders = minSettledOrderCount != null && minSettledOrderCount > 0;
        boolean hasActive = minDirectActiveCount != null && minDirectActiveCount > 0;
        if (!hasSales && !hasOrders && !hasActive) {
            return false;
        }
        boolean salesOk = !hasSales || settledSalesAmount >= minSettledSalesAmount;
        boolean ordersOk = !hasOrders || settledOrderCount >= minSettledOrderCount;
        boolean activeOk = !hasActive || directActiveCount >= minDirectActiveCount;
        if (matchMode == MatchMode.ANY) {
            return (hasSales && salesOk) || (hasOrders && ordersOk) || (hasActive && activeOk);
        }
        return salesOk && ordersOk && activeOk;
    }
}
