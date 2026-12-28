package com.ld.dms.integration.application.callback;

import com.ld.dms.integration.domain.CallbackEventType;
import com.ld.dms.integration.domain.CallbackProcessStatus;

import java.time.LocalDateTime;

/**
 * 租户端回调日志分页查询条件：时间范围按 created_at 左闭右开 [from, to)，sortBy 仅允许 createdAt / id。
 */
public record CallbackLogQuery(String channelCode,
                               CallbackEventType eventType,
                               CallbackProcessStatus processStatus,
                               String eventId,
                               LocalDateTime from,
                               LocalDateTime to,
                               String sortBy,
                               String sortDir,
                               int pageNo,
                               int pageSize) {
}
