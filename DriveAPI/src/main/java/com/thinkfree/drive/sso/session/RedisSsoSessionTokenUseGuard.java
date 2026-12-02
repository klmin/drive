package com.thinkfree.drive.sso.session;

import com.thinkfree.drive.global.redis.DriveRedisProperty;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;

/**
 * 서버 여러 대가 같이 보는 사용 표시 — 키 {@code <prefix>sso-st:<tenantSeq>:<jti>} 를 {@code SET NX PX} 로 둔다.
 * Redis 에 닿지 못하면 로그인을 막지 않고 서버 안 표시로 대신한다(같은 서버로 다시 들어온 재사용은 여전히 막힌다).
 */
@Slf4j
public class RedisSsoSessionTokenUseGuard implements SsoSessionTokenUseGuard {

    private final StringRedisTemplate redis;
    private final DriveRedisProperty property;
    private final SsoSessionTokenUseGuard fallback;

    public RedisSsoSessionTokenUseGuard(StringRedisTemplate redis, DriveRedisProperty property, SsoSessionTokenUseGuard fallback) {
        this.redis = redis;
        this.property = property;
        this.fallback = fallback;
    }

    String key(int tenantSeq, String tokenId) {
        return property.key("sso-st", String.valueOf(tenantSeq), tokenId);
    }

    @Override
    public boolean markUsed(int tenantSeq, String tokenId, Duration ttl) {
        try {
            Boolean first = redis.opsForValue().setIfAbsent(key(tenantSeq, tokenId), "1", ttl);
            if (first != null) {
                return first;
            }
            log.warn("[SSO] 세션 토큰 사용 표시 결과를 받지 못해 서버 안 표시로 대신함");
        } catch (RuntimeException e) {
            log.warn("[SSO] 세션 토큰 사용 표시를 Redis 에 남기지 못해 서버 안 표시로 대신함", e);
        }
        return fallback.markUsed(tenantSeq, tokenId, ttl);
    }
}
