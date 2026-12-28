package com.ld.dms.settlement.application.account;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * 结算账户分布式锁辅助：短等待 + 短 TTL，配合账户 version 乐观锁使用。
 */
@Component
public class SettlementAccountLockHelper {

    private static final String LOCK_KEY_PREFIX = "dms:settlement:acct-lock:";
    private static final String LOCK_CONFLICT_MESSAGE = "结算账户正在处理中，请稍后重试";
    private static final String OPTIMISTIC_CONFLICT_MESSAGE = "结算账户并发更新冲突，请重试";

    private final RedissonClient redissonClient;
    private final long waitTimeMillis;
    private final long leaseTimeMillis;

    public SettlementAccountLockHelper(RedissonClient redissonClient) {
        this(redissonClient, 2000L, 15000L);
    }

    @Autowired
    public SettlementAccountLockHelper(RedissonClient redissonClient,
                                       @Value("${dms.settlement.account-lock.wait-ms:2000}") long waitTimeMillis,
                                       @Value("${dms.settlement.account-lock.lease-ms:15000}") long leaseTimeMillis) {
        this.redissonClient = Objects.requireNonNull(redissonClient, "redissonClient");
        this.waitTimeMillis = waitTimeMillis;
        this.leaseTimeMillis = leaseTimeMillis;
    }

    public <T> T executeWithAccountLock(long tenantId, long distributorId, Supplier<T> action) {
        Objects.requireNonNull(action, "action");
        RLock lock = redissonClient.getLock(
                LOCK_KEY_PREFIX + tenantId + ":" + distributorId);
        boolean acquired;
        try {
            acquired = lock.tryLock(waitTimeMillis, leaseTimeMillis, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.CONFLICT, LOCK_CONFLICT_MESSAGE);
        }
        if (!acquired) {
            throw new BusinessException(ErrorCode.CONFLICT, LOCK_CONFLICT_MESSAGE);
        }
        try {
            return action.get();
        } finally {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    public void runWithAccountLock(long tenantId, long distributorId, Runnable action) {
        Objects.requireNonNull(action, "action");
        executeWithAccountLock(tenantId, distributorId, () -> {
            action.run();
            return null;
        });
    }

    public void assertOptimisticUpdateSucceeded(int updatedRows) {
        if (updatedRows == 0) {
            throw new BusinessException(ErrorCode.CONFLICT, OPTIMISTIC_CONFLICT_MESSAGE);
        }
    }
}
