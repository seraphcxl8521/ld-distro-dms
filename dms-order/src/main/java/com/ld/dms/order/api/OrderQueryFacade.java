package com.ld.dms.order.api;

/**
 * 分销订单查询对外 Facade。
 */
public interface OrderQueryFacade {

    boolean existsByExternalOrderNo(long tenantId, String channelCode, String externalOrderNo);
}
