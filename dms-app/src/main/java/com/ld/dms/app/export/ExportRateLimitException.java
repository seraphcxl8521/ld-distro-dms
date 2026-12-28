package com.ld.dms.app.export;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;

/**
 * 导出频次限流异常：携带 Retry-After 秒数，由 GlobalExceptionHandler 映射为 429。
 */
public class ExportRateLimitException extends BusinessException {

    private final long retryAfterSeconds;

    public ExportRateLimitException(long retryAfterSeconds) {
        super(ErrorCode.TOO_MANY_REQUESTS, "导出过于频繁，请 " + retryAfterSeconds + " 秒后重试");
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
