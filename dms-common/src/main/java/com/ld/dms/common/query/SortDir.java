package com.ld.dms.common.query;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;

import java.util.Locale;

/**
 * 列表排序方向：缺省 DESC，大小写不敏感，非法值返回 400。
 */
public enum SortDir {

    ASC,
    DESC;

    public static final SortDir DEFAULT = DESC;

    public static SortDir parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return DEFAULT;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "ASC" -> ASC;
            case "DESC" -> DESC;
            default -> throw new BusinessException(ErrorCode.BAD_REQUEST, "sortDir 仅支持 ASC 或 DESC");
        };
    }
}
