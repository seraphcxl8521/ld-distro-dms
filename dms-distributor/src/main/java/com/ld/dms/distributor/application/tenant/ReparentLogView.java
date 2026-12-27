package com.ld.dms.distributor.application.tenant;

import java.time.LocalDateTime;

/**
 * 移线历史视图。
 */
public record ReparentLogView(long id,
                              long distributorId,
                              Long oldParentId,
                              Long newParentId,
                              String oldAncestorPath,
                              String newAncestorPath,
                              Integer affectedSubtreeCount,
                              String reason,
                              Long operatorId,
                              LocalDateTime createdAt) {
}
