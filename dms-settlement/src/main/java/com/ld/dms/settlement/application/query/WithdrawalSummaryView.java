package com.ld.dms.settlement.application.query;

import com.ld.dms.settlement.domain.PayoutChannel;
import com.ld.dms.settlement.domain.WithdrawalStatus;

import java.time.LocalDateTime;

/**
 * 提现申请单摘要视图：仅携带脱敏收款信息，绝不暴露密文或明文。
 */
public record WithdrawalSummaryView(long id,
                                    String withdrawNo,
                                    long distributorId,
                                    long accountId,
                                    long applyAmount,
                                    long feeAmount,
                                    long actualAmount,
                                    PayoutChannel payoutChannel,
                                    String payeeInfoMasked,
                                    WithdrawalStatus status,
                                    Long reviewerId,
                                    LocalDateTime reviewedAt,
                                    LocalDateTime paidAt,
                                    LocalDateTime terminatedAt,
                                    String rejectOrTerminateReason,
                                    LocalDateTime createdAt,
                                    LocalDateTime updatedAt) {
}
