package com.ld.dms.assistant.spi;

import com.cxl.ai.copilot.core.security.EphemeralStateStore;
import com.cxl.ai.copilot.core.security.InMemoryEphemeralStateStore;
import com.cxl.ai.copilot.satoken.RedissonEphemeralStateStore;
import org.redisson.api.RedissonClient;

import java.time.Duration;
import java.util.Optional;

/**
 * 基于 Redisson 的短态存储；单测或未装配 RedissonClient 时回退进程内实现。
 */
public class DmsEphemeralStateStore implements EphemeralStateStore {

    private final EphemeralStateStore delegate;

    public DmsEphemeralStateStore(RedissonClient redissonClient) {
        this.delegate = redissonClient == null
                ? new InMemoryEphemeralStateStore()
                : new RedissonEphemeralStateStore(redissonClient);
    }

    @Override
    public void put(String key, String value, Duration ttl) {
        delegate.put(key, value, ttl);
    }

    @Override
    public Optional<String> consume(String key) {
        return delegate.consume(key);
    }
}
