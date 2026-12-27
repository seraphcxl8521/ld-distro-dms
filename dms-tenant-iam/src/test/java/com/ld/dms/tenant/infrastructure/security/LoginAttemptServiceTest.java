package com.ld.dms.tenant.infrastructure.security;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LoginAttemptServiceTest {

    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOps;
    private LoginAttemptService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        service = new LoginAttemptService(redisTemplate);
    }

    @Test
    void keyFormatUsesChannelTenantAndLowercasedUsername() {
        assertThat(LoginAttemptService.buildKey("tenant", 7L, "AdminUser"))
                .isEqualTo("dms:iam:login:fail:tenant:7:adminuser");
    }

    @Test
    void checkNotLockedPassesBelowThresholdAndThrowsAtThreshold() {
        when(valueOps.get("dms:iam:login:fail:tenant:7:admin")).thenReturn(null, "4", "5", "not-a-number");
        String key = "dms:iam:login:fail:tenant:7:admin";

        service.checkNotLocked("tenant", 7L, "ADMIN");
        service.checkNotLocked("tenant", 7L, "ADMIN");
        assertThatThrownBy(() -> service.checkNotLocked("tenant", 7L, "ADMIN"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_LOCKED);
        service.checkNotLocked("tenant", 7L, "ADMIN");

        verify(valueOps, org.mockito.Mockito.times(4)).get(key);
    }

    @Test
    void recordFailureIncrementsAndRefreshesLockDuration() {
        String key = "dms:iam:login:fail:platform:0:root";

        service.recordFailure("platform", 0L, "Root");

        verify(valueOps).increment(key);
        verify(redisTemplate).expire(key, Duration.ofMinutes(15));
        assertThat(LoginAttemptService.MAX_FAILURES).isEqualTo(5);
        assertThat(LoginAttemptService.LOCK_DURATION).isEqualTo(Duration.ofMinutes(15));
    }

    @Test
    void clearFailuresDeletesSameKey() {
        service.clearFailures("distributor", 9L, "MobUser");

        verify(redisTemplate).delete("dms:iam:login:fail:distributor:9:mobuser");
    }

    @Test
    void recordFailureNeverTouchesOtherKeys() {
        service.recordFailure("tenant", 7L, "admin");

        verify(redisTemplate).expire(org.mockito.ArgumentMatchers.eq("dms:iam:login:fail:tenant:7:admin"),
                org.mockito.ArgumentMatchers.any(Duration.class));
        verify(redisTemplate, org.mockito.Mockito.never()).delete(anyString());
    }
}
