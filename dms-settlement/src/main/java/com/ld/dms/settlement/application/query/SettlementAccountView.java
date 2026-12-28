package com.ld.dms.settlement.application.query;

import com.ld.dms.settlement.domain.SettlementAccountStatus;

import java.time.LocalDateTime;

/**
 * 结算账户只读视图。
 */
public record SettlementAccountView(long accountId,
                                   long tenantId,
                                   long distributorId,
                                   long frozenAmount,
                                   long withdrawableAmount,
                                   long pendingWithdrawAmount,
                                   long arrearsAmount,
                                   SettlementAccountStatus status,
                                   LocalDateTime updatedAt) {
}
