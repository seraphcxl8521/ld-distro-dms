package com.ld.dms.settlement.application.query;

import com.ld.dms.settlement.domain.PayoutChannel;
import com.ld.dms.settlement.domain.PayoutOrderStatus;

import java.time.LocalDateTime;

/**
 * 打款执行单只读视图。
 */
public record PayoutOrderView(long id,
                              String payoutNo,
                              long withdrawalId,
                              int attemptNo,
                              PayoutChannel payoutChannel,
                              long amount,
                              String channelTradeNo,
                              PayoutOrderStatus status,
                              String failCode,
                              String failMessage,
                              LocalDateTime nextQueryAt,
                              LocalDateTime paidAt,
                              LocalDateTime failedAt,
                              LocalDateTime createdAt) {
}
