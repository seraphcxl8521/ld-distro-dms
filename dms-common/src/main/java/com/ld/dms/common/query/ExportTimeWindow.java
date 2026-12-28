package com.ld.dms.common.query;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;

import java.time.LocalDateTime;

/**
 * 已校验的导出时间窗，语义为左闭右开 {@code [from, to)}。
 */
public record ExportTimeWindow(LocalDateTime from, LocalDateTime to) {

    public static final int DEFAULT_MAX_DAYS = 93;

    public ExportTimeWindow {
        if (from == null || to == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "导出必须同时指定 from 与 to");
        }
        if (!from.isBefore(to)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "时间范围非法：from 必须早于 to");
        }
    }

    public static ExportTimeWindow of(LocalDateTime from, LocalDateTime to) {
        return TimeRangeValidator.validateExportWindow(from, to);
    }

    public static ExportTimeWindow of(LocalDateTime from, LocalDateTime to, int maxDays) {
        return TimeRangeValidator.validateExportWindow(from, to, maxDays);
    }
}
