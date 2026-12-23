package com.stowbase.global.redis;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Redis 설정 — docs/design/scaling-strategy.md §2-3.
 *
 * <p>Redis 는 필수 구성요소다(끄는 스위치 없음). 다만 Redis 장애가 서비스 중단이 되면 안 된다 —
 * 기능마다 장애 시 동작(DB 로 조회, 메모리로 대신, TTL 로 반영)을 따로 정한다.
 * 연결 정보는 Spring 표준 {@code spring.data.redis.*}(환경변수 {@code STOWBASE_REDIS_HOST} 등).
 *
 * @param keyPrefix 모든 키 앞에 붙이는 접두어 — 여러 설치가 Redis 하나를 같이 쓸 때 키가 섞이지 않게. 테넌트 구분은 각 기능의 키에 tenantSeq 로 넣는다
 */
@ConfigurationProperties("stowbase.redis")
public record StowbaseRedisProperty(
        @DefaultValue("stowbase:") String keyPrefix
) {

    public StowbaseRedisProperty {
        if (keyPrefix == null || keyPrefix.isBlank()) {
            keyPrefix = "stowbase:";
        }
    }

    /** 접두어를 붙인 키 — 예: {@code key("bl", hash)} → {@code stowbase:bl:hash} */
    public String key(String... parts) {
        return keyPrefix + String.join(":", parts);
    }
}
