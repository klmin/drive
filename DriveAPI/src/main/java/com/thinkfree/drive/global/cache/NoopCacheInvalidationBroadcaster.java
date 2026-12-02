package com.thinkfree.drive.global.cache;

/** 다른 WAS 에 알리지 않는 구현 — 빈이 아니다. 캐시를 직접 만드는 단위 테스트(각 캐시의 기본 생성자)용 */
public class NoopCacheInvalidationBroadcaster implements CacheInvalidationBroadcaster {

    public static final NoopCacheInvalidationBroadcaster INSTANCE = new NoopCacheInvalidationBroadcaster();

    @Override
    public void broadcast(String cacheName, String key) {
        // 로컬 캐시만 쓰는 구성 — 할 일 없음
    }
}
