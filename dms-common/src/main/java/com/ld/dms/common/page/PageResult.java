package com.ld.dms.common.page;

import java.util.List;

/**
 * 统一分页响应结构：{ "items": [...], "total": 0, "pageNo": 1, "pageSize": 20 }。
 */
public record PageResult<T>(List<T> items, long total, int pageNo, int pageSize) {

    public PageResult {
        items = items == null ? List.of() : List.copyOf(items);
    }
}
