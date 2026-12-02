package com.thinkfree.drive.sso.session;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;

import java.time.Duration;

/**
 * 이 서버 안에서만 기억하는 사용 표시. Redis 를 쓰지 않는 설치(서버 한 대 전제)와, Redis 장애 때의 대안으로 쓴다.
 * 서버가 여러 대인데 Redis 가 없으면 같은 서버로 다시 들어온 재사용만 막는다.
 */
public class LocalSsoSessionTokenUseGuard implements SsoSessionTokenUseGuard {

    /** 세션 토큰 수명이 1분이라 몰려도 이 정도면 충분하다. 넘치면 오래된 표시부터 밀려난다 */
    private static final long MAX_ENTRIES = 100_000;

    private final Cache<String, Duration> used = Caffeine.newBuilder()
            .maximumSize(MAX_ENTRIES)
            .expireAfter(new Expiry<String, Duration>() {
                @Override
                public long expireAfterCreate(String key, Duration ttl, long currentTime) {
                    return ttl.toNanos();
                }

                @Override
                public long expireAfterUpdate(String key, Duration ttl, long currentTime, long currentDuration) {
                    return currentDuration;
                }

                @Override
                public long expireAfterRead(String key, Duration ttl, long currentTime, long currentDuration) {
                    return currentDuration;
                }
            })
            .build();

    @Override
    public boolean markUsed(int tenantSeq, String tokenId, Duration ttl) {
        return used.asMap().putIfAbsent(tenantSeq + ":" + tokenId, ttl) == null;
    }
}
