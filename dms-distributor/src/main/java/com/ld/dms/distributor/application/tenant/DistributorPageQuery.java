package com.ld.dms.distributor.application.tenant;

import com.ld.dms.common.page.PageQuery;
import com.ld.dms.distributor.domain.DistributorStatus;

/**
 * 租户后台分销商分页查询条件：mobile 为完整手机号，经盲索引精确匹配。
 */
public record DistributorPageQuery(PageQuery page,
                                   DistributorStatus status,
                                   Long tierId,
                                   String distributorNo,
                                   String inviteCode,
                                   String mobile,
                                   String keyword) {

    public DistributorPageQuery {
        page = page == null ? PageQuery.of(null, null) : page;
    }
}
