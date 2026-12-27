package com.ld.dms.common.page;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;

/**
 * 分页查询参数：pageNo 默认 1 且最小 1，pageSize 默认 20 且最大 100。
 */
public record PageQuery(int pageNo, int pageSize) {

    public static final int DEFAULT_PAGE_NO = 1;
    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;

    public static PageQuery of(Integer pageNo, Integer pageSize) {
        return new PageQuery(
                pageNo == null ? DEFAULT_PAGE_NO : pageNo,
                pageSize == null ? DEFAULT_PAGE_SIZE : pageSize);
    }

    public PageQuery validate() {
        if (pageNo < 1) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "pageNo 必须大于等于 1");
        }
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "pageSize 必须在 1 到 100 之间");
        }
        return this;
    }

    public long offset() {
        return (long) (pageNo - 1) * pageSize;
    }
}
