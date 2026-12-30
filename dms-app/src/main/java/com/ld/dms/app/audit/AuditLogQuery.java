package com.ld.dms.app.audit;

import java.time.LocalDateTime;

/**
 * 租户端操作日志分页查询条件：时间范围语义为左闭右开 [from, to)。
 */
public record AuditLogQuery(Long operatorId,
                            String channel,
                            String action,
                            String result,
                            LocalDateTime from,
                            LocalDateTime to,
                            String sortBy,
                            String sortDir,
                            int pageNo,
                            int pageSize) {
}
