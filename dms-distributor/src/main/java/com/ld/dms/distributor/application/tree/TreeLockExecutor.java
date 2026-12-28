package com.ld.dms.distributor.application.tree;

import com.ld.dms.distributor.domain.DistributorTreeConstants;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * 租户级分布式锁执行器：在持锁块内开启事务，确保锁在事务提交/回滚之后才释放，
 * 避免事务未提交锁已释放导致并发脏读。
 */
@Component
public class TreeLockExecutor {

    private final ObjectProvider<RedissonClient> redissonClientProvider;
    private final TransactionTemplate transactionTemplate;

    public TreeLockExecutor(ObjectProvider<RedissonClient> redissonClientProvider,
                            PlatformTransactionManager transactionManager) {
        this.redissonClientProvider = redissonClientProvider;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public <T> T executeWithTenantLock(long tenantId, Supplier<T> action) {
        Objects.requireNonNull(action, "action");
        RedissonClient client = redissonClientProvider.getIfAvailable();
        if (client == null) {
            throw new IllegalStateException("RedissonClient 未装配，无法获取分销商关系树租户锁");
        }
        RLock lock = client.getLock(DistributorTreeConstants.TREE_LOCK_KEY_PREFIX + tenantId);
        lock.lock();
        try {
            return transactionTemplate.execute(status -> action.get());
        } finally {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }
}
