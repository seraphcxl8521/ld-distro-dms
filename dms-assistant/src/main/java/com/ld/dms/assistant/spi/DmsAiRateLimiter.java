package com.ld.dms.assistant.spi;

import com.cxl.ai.copilot.core.principal.PrincipalContext;
import com.cxl.ai.copilot.core.principal.PrincipalResolver;
import com.cxl.ai.copilot.core.security.AiRateLimiter;
import com.cxl.ai.copilot.core.security.InMemoryRateLimiter;
import com.cxl.ai.copilot.satoken.RedissonRateLimiter;
import org.redisson.api.RedissonClient;

/**
 * 基于 Redisson 滑动窗口的限流器；单测或未装配 RedissonClient 时回退进程内实现。
 */
public class DmsAiRateLimiter implements AiRateLimiter {

    private final AiRateLimiter delegate;

    public DmsAiRateLimiter(RedissonClient redissonClient) {
        this.delegate = redissonClient == null
                ? new InMemoryRateLimiter()
                : new RedissonRateLimiter(redissonClient);
    }

    @Override
    public Decision tryAcquire(String key, int limit, int windowSeconds) {
        return delegate.tryAcquire(key, limit, windowSeconds);
    }
}
