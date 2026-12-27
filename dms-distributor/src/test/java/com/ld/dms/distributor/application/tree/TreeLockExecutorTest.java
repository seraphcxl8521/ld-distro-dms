package com.ld.dms.distributor.application.tree;

import com.ld.dms.distributor.domain.DistributorTreeConstants;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TreeLockExecutorTest {

    @Test
    void lockIsAcquiredBeforeTransactionAndReleasedAfterCommit() {
        List<String> events = new ArrayList<>();
        RLock lock = mock(RLock.class);
        RedissonClient client = mock(RedissonClient.class);
        when(client.getLock(DistributorTreeConstants.TREE_LOCK_KEY_PREFIX + 7L)).thenReturn(lock);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        org.mockito.Mockito.doAnswer(invocation -> {
            events.add("lock");
            return null;
        }).when(lock).lock();
        org.mockito.Mockito.doAnswer(invocation -> {
            events.add("unlock");
            return null;
        }).when(lock).unlock();
        RecordingTransactionManager txManager = new RecordingTransactionManager(events);
        TreeLockExecutor executor = new TreeLockExecutor(providerOf(client), txManager);

        String result = executor.executeWithTenantLock(7L, () -> {
            events.add("work");
            return "ok";
        });

        assertThat(result).isEqualTo("ok");
        assertThat(events).containsExactly("lock", "begin", "work", "commit", "unlock");
        assertThat(txManager.committed).isTrue();
        verify(client).getLock("dms:dst:tree:lock:7");
    }

    @Test
    void lockIsReleasedWhenTransactionFails() {
        RLock lock = mock(RLock.class);
        RedissonClient client = mock(RedissonClient.class);
        when(client.getLock(anyString())).thenReturn(lock);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        RecordingTransactionManager txManager = new RecordingTransactionManager(new ArrayList<>());
        TreeLockExecutor executor = new TreeLockExecutor(providerOf(client), txManager);

        assertThatThrownBy(() -> executor.executeWithTenantLock(7L, () -> {
            throw new IllegalStateException("boom");
        })).isInstanceOf(IllegalStateException.class);

        verify(lock).unlock();
        assertThat(txManager.rolledBack).isTrue();
        assertThat(txManager.committed).isFalse();
    }

    @Test
    void failsFastWhenRedissonClientMissing() {
        ObjectProvider<RedissonClient> emptyProvider = providerOf(null);
        TreeLockExecutor executor = new TreeLockExecutor(emptyProvider,
                new RecordingTransactionManager(new ArrayList<>()));

        assertThatThrownBy(() -> executor.executeWithTenantLock(7L, () -> "ok"))
                .isInstanceOf(IllegalStateException.class);
    }

    private <T> ObjectProvider<T> providerOf(T bean) {
        return new ObjectProvider<>() {
            @Override
            public T getObject(Object... args) {
                return bean;
            }

            @Override
            public T getIfAvailable() {
                return bean;
            }

            @Override
            public T getIfUnique() {
                return bean;
            }

            @Override
            public T getObject() {
                return bean;
            }
        };
    }

    private static final class RecordingTransactionManager implements org.springframework.transaction.PlatformTransactionManager {
        private final List<String> events;
        boolean committed;
        boolean rolledBack;

        private RecordingTransactionManager(List<String> events) {
            this.events = events;
        }

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            events.add("begin");
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus status) {
            committed = true;
            events.add("commit");
        }

        @Override
        public void rollback(TransactionStatus status) {
            rolledBack = true;
            events.add("rollback");
        }
    }
}
