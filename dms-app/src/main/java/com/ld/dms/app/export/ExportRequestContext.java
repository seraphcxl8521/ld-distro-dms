package com.ld.dms.app.export;

import com.ld.dms.common.export.ExportChannel;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * 导出请求上下文。operatorId 在租户端为当前操作员 ID，分销商端为当前登录分销商 ID；
 * filterSummary 严禁包含明文 PII。
 */
public record ExportRequestContext(
        long tenantId,
        ExportChannel channel,
        long operatorId,
        String documentType,
        String fileNamePrefix,
        String filterSummary,
        LocalDateTime from,
        LocalDateTime to) {

    public ExportRequestContext {
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(documentType, "documentType");
        Objects.requireNonNull(fileNamePrefix, "fileNamePrefix");
        filterSummary = filterSummary == null ? "" : filterSummary;
    }
}
