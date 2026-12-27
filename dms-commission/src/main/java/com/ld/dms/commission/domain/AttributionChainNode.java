package com.ld.dms.commission.domain;

/**
 * 归因链节点：分销商 ID 与快照等级序号。
 */
public record AttributionChainNode(long distributorId, int tierLevel) {
}
