package com.ld.dms.tenant.infrastructure.security;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Locale;
import java.util.Objects;

/**
 * 登录防爆破：按通道 + 租户 + 用户名（统一小写）统计连续失败次数，达到阈值后锁定 15 分钟。
 */
@Component
public class LoginAttemptService {

    public static final int MAX_FAILURES = 5;
    public static final Duration LOCK_DURATION = Duration.ofMinutes(15);
    private static final String KEY_PREFIX = "dms:iam:login:fail:";

    private final StringRedisTemplate redisTemplate;

    public LoginAttemptService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public void checkNotLocked(String channel, long tenantId, String username) {
        String value = redisTemplate.opsForValue().get(buildKey(channel, tenantId, username));
        if (value != null && parseFailures(value) >= MAX_FAILURES) {
            throw new BusinessException(ErrorCode.ACCOUNT_LOCKED);
        }
    }

    public void recordFailure(String channel, long tenantId, String username) {
        String key = buildKey(channel, tenantId, username);
        ValueOperations<String, String> ops = redisTemplate.opsForValue();
        ops.increment(key);
        redisTemplate.expire(key, LOCK_DURATION);
    }

    public void clearFailures(String channel, long tenantId, String username) {
        redisTemplate.delete(buildKey(channel, tenantId, username));
    }

    static String buildKey(String channel, long tenantId, String username) {
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(username, "username");
        return KEY_PREFIX + channel + ":" + tenantId + ":" + username.toLowerCase(Locale.ROOT);
    }

    private static long parseFailures(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}
