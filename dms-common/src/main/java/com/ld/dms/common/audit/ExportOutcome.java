package com.ld.dms.common.audit;

/**
 * 导出审计结果。
 */
public enum ExportOutcome {
    SUCCESS,
    REJECTED_LIMIT,
    RATE_LIMITED,
    ERROR
}
