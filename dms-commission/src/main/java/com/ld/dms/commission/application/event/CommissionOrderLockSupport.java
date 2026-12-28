package com.ld.dms.commission.application.event;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * 分润订单级分布式锁：按租户与订单串行化算佣、结算与冲正处理。
 */
@Component
public class CommissionOrderLockSupport {

    private static final String LOCK_KEY_PREFIX = "dms:commission:order-lock:";
    private static final String LOCK_CONFLICT_MESSAGE = "分润订单正在处理中，请稍后重试";
    private static final long LOCK_WAIT_SECONDS = 2L;
    private static final long LOCK_LEASE_SECONDS = 15L;

    private final RedissonClient redissonClient;

    public CommissionOrderLockSupport(RedissonClient redissonClient) {
        this.redissonClient = Objects.requireNonNull(redissonClient, "redissonClient");
    }

    public <T> T executeWithOrderLock(long tenantId, long orderId, Supplier<T> action) {
        Objects.requireNonNull(action, "action");
        RLock lock = redissonClient.getLock(LOCK_KEY_PREFIX + tenantId + ":" + orderId);
        boolean acquired;
        try {
            acquired = lock.tryLock(LOCK_WAIT_SECONDS, LOCK_LEASE_SECONDS, TimeUnit.SECONDS);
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

    public void runWithOrderLock(long tenantId, long orderId, Runnable action) {
        Objects.requireNonNull(action, "action");
        executeWithOrderLock(tenantId, orderId, () -> {
            action.run();
            return null;
        });
    }
}
