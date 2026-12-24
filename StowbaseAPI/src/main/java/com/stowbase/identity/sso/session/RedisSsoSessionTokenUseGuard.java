package com.stowbase.identity.sso.session;

import com.stowbase.common.redis.StowbaseRedisProperty;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 서버 여러 대가 같이 보는 사용 표시 — 키 {@code <prefix>sso-st:<tenantSeq>:<jti>} 를 {@code SET NX PX} 로 둔다.
 * Redis 에 닿지 못하면 로그인을 막지 않고 서버 안 표시로 대신한다(같은 서버로 다시 들어온 재사용은 여전히 막힌다).
 */
@Slf4j
@Component
public class RedisSsoSessionTokenUseGuard implements SsoSessionTokenUseGuard {

    private final StringRedisTemplate redis;
    private final StowbaseRedisProperty property;
    private final SsoSessionTokenUseGuard fallback;

    @Autowired
    public RedisSsoSessionTokenUseGuard(StringRedisTemplate redis, StowbaseRedisProperty property) {
        this(redis, property, new LocalSsoSessionTokenUseGuard());
    }

    RedisSsoSessionTokenUseGuard(
            StringRedisTemplate redis, StowbaseRedisProperty property, SsoSessionTokenUseGuard fallback) {
        this.redis = redis;
        this.property = property;
        this.fallback = fallback;
    }

    String key(int tenantSeq, String tokenId) {
        return property.key("sso-st", String.valueOf(tenantSeq), tokenId);
    }

    /**
     * 서버 안 표시는 Redis 결과와 상관없이 항상 남기고, 둘 다 처음이어야 통과시킨다.
     * Redis 로 통과시킨 토큰이 장애 뒤 같은 서버로 다시 오거나, 장애 중 서버 안 표시로 통과시킨 토큰이 Redis 복구 뒤 다시 와도 막힌다.
     * 서버 안에서 이미 쓴 토큰은 Redis 를 부르지 않고 바로 거절한다 — 같은 서버에 동시에 온 두 요청 중 늦은 쪽이 Redis 키를 먼저 잡아
     * 둘 다 거절되는 일이 없게.
     */
    @Override
    public boolean markUsed(int tenantSeq, String tokenId, Duration ttl) {
        if (!fallback.markUsed(tenantSeq, tokenId, ttl)) {
            return false;
        }
        try {
            Boolean first = redis.opsForValue().setIfAbsent(key(tenantSeq, tokenId), "1", ttl);
            if (first != null) {
                return first;
            }
            log.warn("[SSO] 세션 토큰 사용 표시 결과를 받지 못해 서버 안 표시로 판정함");
        } catch (RuntimeException e) {
            log.warn("[SSO] 세션 토큰 사용 표시를 Redis 에 남기지 못해 서버 안 표시로 판정함", e);
        }
        return true; // 서버 안에서는 처음
    }
}
