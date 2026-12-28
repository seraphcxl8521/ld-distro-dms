package com.ld.dms.common.query;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;

import java.time.LocalDateTime;

/**
 * 列表查询与导出的时间范围校验，统一语义为左闭右开 {@code [from, to)}。
 */
public final class TimeRangeValidator {

    private TimeRangeValidator() {
    }

    /**
     * 列表查询时间范围：from/to 均可选，两者都传时要求 from 早于 to。
     */
    public static void validateOptionalRange(LocalDateTime from, LocalDateTime to) {
        if (from != null && to != null && !from.isBefore(to)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "时间范围非法：from 必须早于 to");
        }
    }

    public static ExportTimeWindow validateExportWindow(LocalDateTime from, LocalDateTime to) {
        return validateExportWindow(from, to, ExportTimeWindow.DEFAULT_MAX_DAYS);
    }

    /**
     * 导出时间窗：from/to 必填，from 早于 to，且跨度不超过 maxDays 天。
     */
    public static ExportTimeWindow validateExportWindow(LocalDateTime from, LocalDateTime to, int maxDays) {
        if (from == null || to == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "导出必须同时指定 from 与 to");
        }
        if (!from.isBefore(to)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "时间范围非法：from 必须早于 to");
        }
        if (to.isAfter(from.plusDays(maxDays))) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "导出时间跨度不能超过 " + maxDays + " 天");
        }
        return new ExportTimeWindow(from, to);
    }
}
