package com.ld.dms.integration.application.callback;

import com.ld.dms.integration.domain.CallbackEventType;
import com.ld.dms.integration.domain.CallbackProcessStatus;

import java.time.LocalDateTime;

/**
 * 回调日志详情视图：含脱敏后的回调原文与首次处理结果摘要（extra_json）。
 */
public record CallbackLogDetailView(long id,
                                    String channelCode,
                                    String eventId,
                                    CallbackEventType eventType,
                                    String payloadJson,
                                    CallbackProcessStatus processStatus,
                                    String errorMessage,
                                    String resultSummaryJson,
                                    LocalDateTime createdAt,
                                    LocalDateTime updatedAt) {
}
