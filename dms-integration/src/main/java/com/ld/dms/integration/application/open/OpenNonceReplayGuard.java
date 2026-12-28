package com.ld.dms.integration.application.open;

import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 开放回调 Nonce 防重放：验签通过后以 SETNX 占用 Nonce，Redis 异常时 Fail-Closed。
 */
@Component
public class OpenNonceReplayGuard {

    public static final Duration NONCE_TTL = Duration.ofSeconds(600);
    private static final int MAX_NONCE_LENGTH = 128;
    private static final String KEY_PREFIX = "dms:open:nonce:";
    private static final Logger log = LoggerFactory.getLogger(OpenNonceReplayGuard.class);

    private final StringRedisTemplate stringRedisTemplate;

    public OpenNonceReplayGuard(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    public void consumeOrReject(long tenantId, String channelCode, String nonce) {
        if (channelCode == null || channelCode.isBlank() || nonce == null || nonce.isBlank()
                || nonce.length() > MAX_NONCE_LENGTH) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "非法请求 Nonce");
        }
        String key = buildKey(tenantId, channelCode, nonce);
        Boolean firstUse;
        try {
            firstUse = stringRedisTemplate.opsForValue().setIfAbsent(key, "1", NONCE_TTL);
        } catch (RuntimeException ex) {
            log.error("Nonce replay guard unavailable, tenantId={}, channelCode={}", tenantId, channelCode, ex);
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "防重放校验服务暂不可用");
        }
        if (Boolean.FALSE.equals(firstUse)) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "请求 Nonce 已使用");
        }
        if (!Boolean.TRUE.equals(firstUse)) {
            log.error("Nonce replay guard returned null result, tenantId={}, channelCode={}", tenantId, channelCode);
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "防重放校验服务暂不可用");
        }
    }

    static String buildKey(long tenantId, String channelCode, String nonce) {
        return KEY_PREFIX + tenantId + ":" + channelCode + ":" + nonce;
    }
}
