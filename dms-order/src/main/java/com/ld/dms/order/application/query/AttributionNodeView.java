package com.ld.dms.order.application.query;

/**
 * 归因快照中的单个链路节点。
 */
public record AttributionNodeView(long distributorId,
                                  int level,
                                  Long tierId,
                                  int tierLevel,
                                  String status) {
}
