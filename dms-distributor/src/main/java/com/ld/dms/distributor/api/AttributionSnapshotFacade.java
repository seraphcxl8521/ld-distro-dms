package com.ld.dms.distributor.api;

import com.ld.dms.distributor.domain.DistributorStatus;

import java.util.List;

/**
 * 归因快照对外 Facade：供 dms-order 在下单时同步获取分销商上级链条快照。
 */
public interface AttributionSnapshotFacade {

    /**
     * 获取直推分销商及其上级链的有序快照。
     */
    List<AttributionNode> snapshotChain(long tenantId, long directDistributorId);

    record AttributionNode(long distributorId, int level, Long tierId, int tierLevel, DistributorStatus status) {
    }
}
