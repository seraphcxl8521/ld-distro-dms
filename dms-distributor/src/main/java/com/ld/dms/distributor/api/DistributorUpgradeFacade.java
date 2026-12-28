package com.ld.dms.distributor.api;

/**
 * 订单结算晋升触发门面：供 dms-order 或 Outbox 消费方在订单结算后调用。
 */
public interface DistributorUpgradeFacade {

    void onOrderSettled(long tenantId, long orderId, long directDistributorId, long commissionableAmountFen);
}
