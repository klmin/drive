package com.stowbase.identity.sso.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.stowbase.common.redis.StowbaseRedisProperty;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

@DisplayName("SSO 세션 토큰 한 번만 쓰기")
class SsoSessionTokenUseGuardTest {

    private static final Duration TTL = Duration.ofMinutes(1);

    @Test
    @DisplayName("서버 안 표시 — 같은 토큰은 두 번째부터 거절, 다른 테넌트의 같은 id 는 별개")
    void localGuardAllowsOnlyOnce() {
        var guard = new LocalSsoSessionTokenUseGuard();

        assertThat(guard.markUsed(10, "jti-1", TTL)).isTrue();
        assertThat(guard.markUsed(10, "jti-1", TTL)).isFalse();
        assertThat(guard.markUsed(20, "jti-1", TTL)).isTrue();
        assertThat(guard.markUsed(10, "jti-2", TTL)).isTrue();
    }

    @Test
    @DisplayName("Redis — 키에 접두어·테넌트·jti 가 들어가고 SET NX 결과를 그대로 따른다")
    @SuppressWarnings("unchecked")
    void redisGuardUsesSetIfAbsent() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(eq("stowbase:sso-st:10:jti-1"), eq("1"), eq(TTL))).thenReturn(true, false);
        var guard = new RedisSsoSessionTokenUseGuard(
                redis, new StowbaseRedisProperty("stowbase:"), new LocalSsoSessionTokenUseGuard());

        assertThat(guard.markUsed(10, "jti-1", TTL)).isTrue();
        assertThat(guard.markUsed(10, "jti-1", TTL)).isFalse();
    }

    @Test
    @DisplayName("Redis 에 닿지 못하면 로그인을 막지 않고 서버 안 표시로 대신한다")
    @SuppressWarnings("unchecked")
    void redisFailureFallsBackToLocal() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenThrow(new RedisConnectionFailureException("down"));
        var guard = new RedisSsoSessionTokenUseGuard(
                redis, new StowbaseRedisProperty("stowbase:"), new LocalSsoSessionTokenUseGuard());

        assertThat(guard.markUsed(10, "jti-1", TTL)).isTrue();
        assertThat(guard.markUsed(10, "jti-1", TTL)).isFalse();
    }

    @Test
    @DisplayName("Redis 로 통과시킨 토큰이 Redis 장애 뒤 같은 서버로 다시 와도 거절")
    @SuppressWarnings("unchecked")
    void usedViaRedisRejectedDuringOutage() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenReturn(true)
                .thenThrow(new RedisConnectionFailureException("down"));
        var guard = new RedisSsoSessionTokenUseGuard(
                redis, new StowbaseRedisProperty("stowbase:"), new LocalSsoSessionTokenUseGuard());

        assertThat(guard.markUsed(10, "jti-1", TTL)).isTrue();
        assertThat(guard.markUsed(10, "jti-1", TTL)).isFalse();
    }

    @Test
    @DisplayName("서버 안에서 이미 쓴 토큰은 Redis 를 부르지 않는다 — 늦은 요청이 Redis 키를 잡아 먼저 온 요청까지 거절되지 않게")
    @SuppressWarnings("unchecked")
    void locallyUsedTokenSkipsRedis() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        var local = new LocalSsoSessionTokenUseGuard();
        local.markUsed(10, "jti-1", TTL); // 같은 서버의 다른 요청이 먼저 표시했다
        var guard = new RedisSsoSessionTokenUseGuard(redis, new StowbaseRedisProperty("stowbase:"), local);

        assertThat(guard.markUsed(10, "jti-1", TTL)).isFalse();
        org.mockito.Mockito.verify(ops, org.mockito.Mockito.never())
                .setIfAbsent(anyString(), anyString(), any(Duration.class));
    }

    @Test
    @DisplayName("Redis 장애 중 서버 안 표시로 통과시킨 토큰이 Redis 복구 뒤 다시 와도 거절")
    @SuppressWarnings("unchecked")
    void usedDuringOutageRejectedAfterRecovery() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenThrow(new RedisConnectionFailureException("down"))
                .thenReturn(true); // 복구 뒤 Redis 에는 표시가 없다
        var guard = new RedisSsoSessionTokenUseGuard(
                redis, new StowbaseRedisProperty("stowbase:"), new LocalSsoSessionTokenUseGuard());

        assertThat(guard.markUsed(10, "jti-1", TTL)).isTrue();
        assertThat(guard.markUsed(10, "jti-1", TTL)).isFalse();
    }
}
