package com.ld.dms.integration.application.open;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OpenNonceReplayGuardTest {

    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOps;
    private OpenNonceReplayGuard guard;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        guard = new OpenNonceReplayGuard(redisTemplate);
    }

    @Test
    void firstUseConsumesNonceWithExpectedKeyAndTtl() {
        String key = "dms:open:nonce:7:mall-01:n-123";
        when(valueOps.setIfAbsent(key, "1", OpenNonceReplayGuard.NONCE_TTL)).thenReturn(Boolean.TRUE);

        guard.consumeOrReject(7L, "mall-01", "n-123");

        verify(valueOps).setIfAbsent(key, "1", java.time.Duration.ofSeconds(600));
        assertThat(OpenNonceReplayGuard.NONCE_TTL).isEqualTo(java.time.Duration.ofSeconds(600));
    }

    @Test
    void duplicateNonceIsRejectedAsUnauthorized() {
        when(valueOps.setIfAbsent(anyString(), anyString(), org.mockito.ArgumentMatchers.any())).thenReturn(Boolean.FALSE);

        assertThatThrownBy(() -> guard.consumeOrReject(7L, "mall-01", "n-123"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("请求 Nonce 已使用")
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.UNAUTHORIZED);
    }

    @Test
    void redisFailureFailsClosedAsInternalError() {
        when(valueOps.setIfAbsent(anyString(), anyString(), org.mockito.ArgumentMatchers.any()))
                .thenThrow(new RedisConnectionFailureException("connection refused"));

        assertThatThrownBy(() -> guard.consumeOrReject(7L, "mall-01", "n-123"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("防重放校验服务暂不可用")
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.INTERNAL_ERROR);
    }

    @Test
    void nullRedisResultFailsClosedAsInternalError() {
        when(valueOps.setIfAbsent(anyString(), anyString(), org.mockito.ArgumentMatchers.any())).thenReturn(null);

        assertThatThrownBy(() -> guard.consumeOrReject(7L, "mall-01", "n-123"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("防重放校验服务暂不可用")
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.INTERNAL_ERROR);
    }

    @Test
    void blankOrOverlongNonceIsRejectedBeforeTouchingRedis() {
        for (String nonce : new String[] {null, "", "   ", "a".repeat(129)}) {
            assertThatThrownBy(() -> guard.consumeOrReject(7L, "mall-01", nonce))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("非法请求 Nonce")
                    .extracting(e -> ((BusinessException) e).getErrorCode())
                    .isEqualTo(ErrorCode.UNAUTHORIZED);
        }
        verify(redisTemplate, org.mockito.Mockito.never()).opsForValue();
    }
}
