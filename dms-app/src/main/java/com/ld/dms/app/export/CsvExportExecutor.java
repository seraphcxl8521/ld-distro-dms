package com.ld.dms.app.export;

import com.ld.dms.common.audit.ExportAuditEvent;
import com.ld.dms.common.audit.ExportAuditLogger;
import com.ld.dms.common.audit.ExportOutcome;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.export.CsvCell;
import com.ld.dms.common.export.SafeCsvWriter;
import com.ld.dms.common.query.TimeRangeValidator;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.LongSupplier;

/**
 * 受控流式 CSV 导出执行器：时间窗校验 -> 频次限流 -> 行数预检 -> 写出响应头与分批 CSV -> 结构化审计。
 * 预检失败时尚未触碰响应流，交由 GlobalExceptionHandler 返回标准 JSON 错误。
 */
@Component
public class CsvExportExecutor {

    public static final int BATCH_SIZE = 1_000;
    private static final String CONTENT_TYPE_CSV = "text/csv; charset=UTF-8";

    private final ExportRateLimiter rateLimiter;
    private final ExportProperties properties;

    public CsvExportExecutor(ExportRateLimiter rateLimiter, ExportProperties properties) {
        this.rateLimiter = Objects.requireNonNull(rateLimiter, "rateLimiter");
        this.properties = Objects.requireNonNull(properties, "properties");
    }

    public <T> void export(ExportRequestContext ctx,
                           LongSupplier countSupplier,
                           BiFunction<Integer, Integer, List<T>> batchFetcher,
                           List<String> headers,
                           Function<T, List<CsvCell>> rowMapper,
                           HttpServletResponse response) {
        TimeRangeValidator.validateExportWindow(ctx.from(), ctx.to());
        int maxRows = properties.maxRows(ctx.channel());
        long startNanos = System.nanoTime();
        long written = 0;
        ExportOutcome outcome = ExportOutcome.ERROR;
        try {
            rateLimiter.acquire(ctx.channel(), ctx.tenantId(), ctx.operatorId());
            long total = countSupplier.getAsLong();
            if (total > maxRows) {
                outcome = ExportOutcome.REJECTED_LIMIT;
                throw new BusinessException(ErrorCode.EXPORT_ROW_LIMIT_EXCEEDED,
                        "导出数据量 " + total + " 行超出单次上限 " + maxRows + " 行，请缩小时间范围或增加筛选条件");
            }
            response.setContentType(CONTENT_TYPE_CSV);
            response.setHeader("Content-Disposition",
                    "attachment; filename=\"" + sanitizeFileName(ctx.fileNamePrefix()) + ".csv\"");
            response.setHeader("Cache-Control", "no-store");
            try (SafeCsvWriter writer = new SafeCsvWriter(response.getOutputStream())) {
                writer.writeHeader(headers);
                int pageNo = 1;
                while (written < maxRows) {
                    List<T> batch = batchFetcher.apply(pageNo++, BATCH_SIZE);
                    if (batch == null || batch.isEmpty()) {
                        break;
                    }
                    for (T row : batch) {
                        if (written >= maxRows) {
                            break;
                        }
                        writer.writeRow(rowMapper.apply(row));
                        written++;
                    }
                    writer.flush();
                }
            }
            outcome = ExportOutcome.SUCCESS;
        } catch (ExportRateLimitException ex) {
            outcome = ExportOutcome.RATE_LIMITED;
            throw ex;
        } catch (IOException ex) {
            throw new UncheckedIOException("导出 CSV 写出失败", ex);
        } finally {
            ExportAuditLogger.log(new ExportAuditEvent(
                    null, ctx.tenantId(), ctx.channel(), ctx.operatorId(),
                    ctx.documentType(), ctx.filterSummary(), written,
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos), outcome));
        }
    }

    static String sanitizeFileName(String prefix) {
        String base = prefix == null ? "" : prefix.trim();
        String sanitized = base.replaceAll("[^A-Za-z0-9._-]", "_");
        return sanitized.isEmpty() ? "export" : sanitized;
    }
}
