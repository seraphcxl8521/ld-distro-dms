package com.ld.dms.assistant.spi;

import com.cxl.ai.copilot.core.security.AiRateLimiter;
import com.cxl.ai.copilot.core.security.EphemeralStateStore;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class DmsAiRateLimiterAndStateStoreTest {

    @Test
    void rateLimiterFallsBackToInMemoryWithoutRedissonClient() {
        DmsAiRateLimiter limiter = new DmsAiRateLimiter(null);

        AiRateLimiter.Decision first = limiter.tryAcquire("assistant:7:7001:minute", 1, 60);
        AiRateLimiter.Decision second = limiter.tryAcquire("assistant:7:7001:minute", 1, 60);

        assertThat(first.allowed()).isTrue();
        assertThat(first.remaining()).isZero();
        assertThat(second.allowed()).isFalse();
        assertThat(second.retryAfterSeconds()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void ephemeralStateStoreFallsBackToInMemoryWithoutRedissonClient() {
        DmsEphemeralStateStore store = new DmsEphemeralStateStore(null);

        store.put("oauth:state:abc", "payload", Duration.ofSeconds(30));

        assertThat(store.consume("oauth:state:abc")).contains("payload");
        assertThat(store.consume("oauth:state:abc")).isEmpty();
    }
}
