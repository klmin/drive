package com.stowbase.common.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class LocalRateLimiterTest {

    @Test
    @DisplayName("메모리 버킷은 규칙 기간보다 먼저 버리지 않는다 — 버리면 꽉 찬 새 버킷이 생겨 한도가 늘어남")
    void localBucketIdleExpiryCoversRulePeriod() {
        assertThat(LocalRateLimiter.idleExpiry(new RateLimitRule("short", 1, Duration.ofMinutes(1))))
                .isEqualTo(LocalRateLimiter.IDLE_EXPIRY);
        assertThat(LocalRateLimiter.idleExpiry(new RateLimitRule("long", 1, Duration.ofHours(1))))
                .isEqualTo(Duration.ofHours(1));
    }
}
