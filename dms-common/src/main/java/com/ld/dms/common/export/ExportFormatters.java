package com.ld.dms.common.export;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * CSV 导出单元格格式化：金额分转元、万分比转百分比、时间统一格式。
 */
public final class ExportFormatters {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private ExportFormatters() {
    }

    public static String formatYuan(Long cents) {
        return cents == null ? "" : BigDecimal.valueOf(cents, 2).toPlainString();
    }

    public static String formatPercent(Integer rateBps) {
        return rateBps == null ? "" : BigDecimal.valueOf(rateBps, 2).toPlainString() + "%";
    }

    public static String formatDateTime(LocalDateTime time) {
        return time == null ? "" : DATE_TIME.format(time);
    }
}
