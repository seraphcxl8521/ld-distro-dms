package com.ld.dms.app.export;

import com.ld.dms.common.export.ExportChannel;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * 导出频次限流：基于 Redis 冷却键（SET NX EX）原子抢占，超频时抛出带剩余秒数的 {@link ExportRateLimitException}。
 */
@Component
public class ExportRateLimiter {

    static final String TENANT_KEY_PREFIX = "dms:export:rl:tenant:";
    static final String DISTRIBUTOR_KEY_PREFIX = "dms:export:rl:distributor:";

    private final StringRedisTemplate redisTemplate;
    private final ExportProperties properties;

    public ExportRateLimiter(StringRedisTemplate redisTemplate, ExportProperties properties) {
        this.redisTemplate = Objects.requireNonNull(redisTemplate, "redisTemplate");
        this.properties = Objects.requireNonNull(properties, "properties");
    }

    /**
     * 获取一次导出许可；分销商通道的 operatorId 传当前登录分销商 ID。
     */
    public void acquire(ExportChannel channel, long tenantId, long operatorId) {
        Objects.requireNonNull(channel, "channel");
        int windowSeconds = properties.rateLimitSeconds(channel);
        String key = buildKey(channel, tenantId, operatorId);
        Boolean acquired = redisTemplate.opsForValue()
                .setIfAbsent(key, "1", Duration.ofSeconds(windowSeconds));
        if (Boolean.TRUE.equals(acquired)) {
            return;
        }
        Long expireSeconds = redisTemplate.getExpire(key, TimeUnit.SECONDS);
        long retryAfterSeconds = expireSeconds == null || expireSeconds < 1 ? 1L : expireSeconds;
        throw new ExportRateLimitException(retryAfterSeconds);
    }

    static String buildKey(ExportChannel channel, long tenantId, long operatorId) {
        String prefix = channel == ExportChannel.DISTRIBUTOR ? DISTRIBUTOR_KEY_PREFIX : TENANT_KEY_PREFIX;
        return prefix + tenantId + ":" + operatorId;
    }
}
