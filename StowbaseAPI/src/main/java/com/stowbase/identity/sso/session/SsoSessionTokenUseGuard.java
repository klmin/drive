package com.stowbase.identity.sso.session;

import java.time.Duration;

/**
 * SSO 세션 토큰(콜백 → {@code /sso/session})을 한 번만 쓰게 한다.
 * 세션 토큰은 상태 없는 서명 JWT 라, 막지 않으면 만료(1분) 전까지 같은 토큰으로 로그인 토큰을 몇 번이든 새로 받을 수 있다.
 */
public interface SsoSessionTokenUseGuard {

    /**
     * 처음 쓰는 토큰이면 사용 표시를 남기고 true, 이미 쓴 토큰이면 false.
     *
     * @param tenantSeq 요청 테넌트 — 키에 넣어 테넌트끼리 섞이지 않게 한다
     * @param tokenId   토큰의 jti
     * @param ttl       표시를 남겨 둘 시간 — 토큰 남은 수명 이상
     */
    boolean markUsed(int tenantSeq, String tokenId, Duration ttl);
}
