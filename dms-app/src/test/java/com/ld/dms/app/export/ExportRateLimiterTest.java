package com.ld.dms.app.export;

import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.export.ExportChannel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ExportRateLimiterTest {

    private final Map<String, Duration> store = new HashMap<>();
    private StringRedisTemplate redisTemplate;
    private ExportRateLimiter limiter;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        store.clear();
        redisTemplate = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenAnswer(invocation -> {
            String key = invocation.getArgument(0);
            Duration ttl = invocation.getArgument(2);
            if (store.containsKey(key)) {
                return false;
            }
            store.put(key, ttl);
            return true;
        });
        when(redisTemplate.getExpire(anyString(), any(TimeUnit.class))).thenAnswer(invocation -> {
            Duration ttl = store.get(invocation.<String>getArgument(0));
            return ttl == null ? -2L : ttl.toSeconds();
        });
        limiter = new ExportRateLimiter(redisTemplate, new ExportProperties());
    }

    @Test
    void firstAcquirePassesAndUsesTenantKeyWithTenSecondWindow() {
        assertThatCode(() -> limiter.acquire(ExportChannel.TENANT, 1001L, 88L)).doesNotThrowAnyException();

        assertThat(store).containsEntry("dms:export:rl:tenant:1001:88", Duration.ofSeconds(10));
    }

    @Test
    void secondAcquireWithinCooldownThrowsWithRemainingRetryAfterSeconds() {
        limiter.acquire(ExportChannel.TENANT, 1001L, 88L);

        assertThatThrownBy(() -> limiter.acquire(ExportChannel.TENANT, 1001L, 88L))
                .isInstanceOf(ExportRateLimitException.class)
                .satisfies(ex -> {
                    ExportRateLimitException rateLimit = (ExportRateLimitException) ex;
                    assertThat(rateLimit.getErrorCode()).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
                    assertThat(rateLimit.getRetryAfterSeconds()).isEqualTo(10L);
                });
    }

    @Test
    void distributorKeyUsesSixtySecondWindowAndIsIsolatedFromTenant() {
        limiter.acquire(ExportChannel.DISTRIBUTOR, 1001L, 88L);

        assertThat(store).containsEntry("dms:export:rl:distributor:1001:88", Duration.ofSeconds(60));
        assertThatThrownBy(() -> limiter.acquire(ExportChannel.DISTRIBUTOR, 1001L, 88L))
                .isInstanceOf(ExportRateLimitException.class)
                .satisfies(ex -> assertThat(((ExportRateLimitException) ex).getRetryAfterSeconds()).isEqualTo(60L));
        assertThatCode(() -> limiter.acquire(ExportChannel.TENANT, 1001L, 88L)).doesNotThrowAnyException();
        assertThatCode(() -> limiter.acquire(ExportChannel.TENANT, 1001L, 89L)).doesNotThrowAnyException();
        assertThatCode(() -> limiter.acquire(ExportChannel.TENANT, 1002L, 88L)).doesNotThrowAnyException();
    }

    @Test
    void missingOrZeroTtlFallsBackToAtLeastOneSecond() {
        when(redisTemplate.opsForValue().setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenReturn(false);
        when(redisTemplate.getExpire(anyString(), any(TimeUnit.class))).thenReturn(0L);

        assertThatThrownBy(() -> limiter.acquire(ExportChannel.TENANT, 1L, 2L))
                .isInstanceOf(ExportRateLimitException.class)
                .satisfies(ex -> assertThat(((ExportRateLimitException) ex).getRetryAfterSeconds()).isEqualTo(1L));
    }

    @Test
    void missingTtlFallsBackToAtLeastOneSecond() {
        when(redisTemplate.opsForValue().setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenReturn(false);
        when(redisTemplate.getExpire(anyString(), any(TimeUnit.class))).thenReturn(-2L);

        assertThatThrownBy(() -> limiter.acquire(ExportChannel.DISTRIBUTOR, 1L, 2L))
                .isInstanceOf(ExportRateLimitException.class)
                .satisfies(ex -> assertThat(((ExportRateLimitException) ex).getRetryAfterSeconds()).isEqualTo(1L));
    }

    @Test
    void configuredWindowsOverrideChannelDefaults() {
        ExportProperties properties = new ExportProperties();
        properties.getRateLimit().setTenantSeconds(3);
        properties.getRateLimit().setDistributorSeconds(7);
        ExportRateLimiter custom = new ExportRateLimiter(redisTemplate, properties);

        custom.acquire(ExportChannel.TENANT, 5L, 6L);
        custom.acquire(ExportChannel.DISTRIBUTOR, 5L, 6L);

        assertThat(store.get("dms:export:rl:tenant:5:6")).isEqualTo(Duration.ofSeconds(3));
        assertThat(store.get("dms:export:rl:distributor:5:6")).isEqualTo(Duration.ofSeconds(7));
    }
}
