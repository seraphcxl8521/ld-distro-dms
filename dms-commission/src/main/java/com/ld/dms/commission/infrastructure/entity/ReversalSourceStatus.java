package com.ld.dms.commission.infrastructure.entity;

/**
 * 冲正来源状态：FROZEN=扣减冻结余额，SETTLED=扣减可提现余额。
 */
public enum ReversalSourceStatus {
    FROZEN,
    SETTLED
}
