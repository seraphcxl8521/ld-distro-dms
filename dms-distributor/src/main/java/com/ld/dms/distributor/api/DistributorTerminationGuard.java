package com.ld.dms.distributor.api;

/**
 * 清退前置校验 SPI：由 dms-app 装配层桥接 dms-settlement 检查余额与欠款，保持模块间单向依赖。
 */
public interface DistributorTerminationGuard {

    void checkCanTerminate(long tenantId, long distributorId, boolean forceClearanceConfirmed);
}
