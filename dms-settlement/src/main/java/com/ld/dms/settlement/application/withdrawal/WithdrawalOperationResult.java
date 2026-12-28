package com.ld.dms.settlement.application.withdrawal;

import com.ld.dms.settlement.domain.WithdrawalStatus;

/**
 * 提现申请/审批/驳回/终止后的操作结果。
 */
public record WithdrawalOperationResult(
        long withdrawalId,
        String withdrawNo,
        WithdrawalStatus status,
        long applyAmount,
        long feeAmount,
        long actualAmount,
        boolean autoApproved) {
}
