package com.ld.dms.order.application.query;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 下单时刻归因快照视图。
 */
public record AttributionSnapshotView(long snapshotId,
                                      long orderId,
                                      long directDistributorId,
                                      Boolean selfPurchaseEnabled,
                                      String ruleVersion,
                                      List<AttributionNodeView> chain,
                                      LocalDateTime createdAt) {

    public AttributionSnapshotView {
        chain = chain == null ? List.of() : List.copyOf(chain);
    }
}
