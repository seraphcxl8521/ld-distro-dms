package com.ld.dms.settlement.application.query;

import com.ld.dms.settlement.domain.LedgerEntryEntity;
import com.ld.dms.settlement.domain.PayoutOrderEntity;
import com.ld.dms.settlement.domain.SettlementAccountEntity;
import com.ld.dms.settlement.domain.SettlementAccountStatus;
import com.ld.dms.settlement.domain.WithdrawalRequestEntity;

import java.util.List;

/**
 * 结算实体到只读视图的转换：只映射脱敏字段，不读取收款密文。
 */
final class SettlementViewConverter {

    private SettlementViewConverter() {
    }

    static SettlementAccountView toAccount(SettlementAccountEntity entity) {
        return new SettlementAccountView(
                longValue(entity.getId()),
                longValue(entity.getTenantId()),
                longValue(entity.getDistributorId()),
                longValue(entity.getFrozenAmount()),
                longValue(entity.getWithdrawableAmount()),
                longValue(entity.getPendingWithdrawAmount()),
                longValue(entity.getArrearsAmount()),
                entity.getStatus(),
                entity.getUpdatedAt());
    }

    static SettlementAccountView defaultAccount(long tenantId, long distributorId) {
        return new SettlementAccountView(
                0L, tenantId, distributorId, 0L, 0L, 0L, 0L, SettlementAccountStatus.NORMAL, null);
    }

    static LedgerEntryView toLedgerEntry(LedgerEntryEntity entity) {
        return new LedgerEntryView(
                longValue(entity.getId()),
                longValue(entity.getAccountId()),
                longValue(entity.getDistributorId()),
                entity.getBizType(),
                entity.getBizNo(),
                entity.getBucket(),
                longValue(entity.getDeltaAmount()),
                longValue(entity.getBalanceBefore()),
                longValue(entity.getBalanceAfter()),
                entity.getCreatedAt());
    }

    static List<LedgerEntryView> toLedgerEntries(List<LedgerEntryEntity> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        return rows.stream().map(SettlementViewConverter::toLedgerEntry).toList();
    }

    static PayoutOrderView toPayoutOrder(PayoutOrderEntity entity) {
        return new PayoutOrderView(
                longValue(entity.getId()),
                entity.getPayoutNo(),
                longValue(entity.getWithdrawalId()),
                intValue(entity.getAttemptNo()),
                entity.getPayoutChannel(),
                longValue(entity.getAmount()),
                entity.getChannelTradeNo(),
                entity.getStatus(),
                entity.getFailCode(),
                entity.getFailMessage(),
                entity.getNextQueryAt(),
                entity.getPaidAt(),
                entity.getFailedAt(),
                entity.getCreatedAt());
    }

    static List<PayoutOrderView> toPayoutOrders(List<PayoutOrderEntity> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        return rows.stream().map(SettlementViewConverter::toPayoutOrder).toList();
    }

    static WithdrawalSummaryView toWithdrawalSummary(WithdrawalRequestEntity entity) {
        return new WithdrawalSummaryView(
                longValue(entity.getId()),
                entity.getWithdrawNo(),
                longValue(entity.getDistributorId()),
                longValue(entity.getAccountId()),
                longValue(entity.getApplyAmount()),
                longValue(entity.getFeeAmount()),
                longValue(entity.getActualAmount()),
                entity.getPayoutChannel(),
                entity.getPayeeInfoMasked(),
                entity.getStatus(),
                entity.getReviewerId(),
                entity.getReviewedAt(),
                entity.getPaidAt(),
                entity.getTerminatedAt(),
                entity.getRejectOrTerminateReason(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    static List<WithdrawalSummaryView> toWithdrawalSummaries(List<WithdrawalRequestEntity> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        return rows.stream().map(SettlementViewConverter::toWithdrawalSummary).toList();
    }

    private static long longValue(Long value) {
        return value == null ? 0L : value;
    }

    private static int intValue(Integer value) {
        return value == null ? 0 : value;
    }
}
