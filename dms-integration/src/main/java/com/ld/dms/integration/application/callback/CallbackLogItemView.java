package com.ld.dms.integration.application.callback;

import com.ld.dms.integration.domain.CallbackEventType;
import com.ld.dms.integration.domain.CallbackProcessStatus;

import java.time.LocalDateTime;

/**
 * 回调日志分页列表项视图（不含原文与结果摘要）。
 */
public record CallbackLogItemView(long id,
                                  String channelCode,
                                  String eventId,
                                  CallbackEventType eventType,
                                  CallbackProcessStatus processStatus,
                                  String errorMessage,
                                  LocalDateTime createdAt,
                                  LocalDateTime updatedAt) {
}
