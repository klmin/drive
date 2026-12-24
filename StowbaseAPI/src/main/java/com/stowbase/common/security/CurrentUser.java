package com.stowbase.common.security;

import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** 인증된 사용자를 가리키는 최소 정보 — 공통 코드·감사 기록이 사용자 모듈을 몰라도 되게 한다 */
public interface CurrentUser {

    Integer getUserSeq();

    String getUserId();

    String getUsername();

    /** API 키로 들어온 외부 API 요청인지 */
    boolean isExternalApi();

    /** 지금 요청의 사용자. 인증되지 않았으면 비어 있다 */
    static Optional<CurrentUser> find() {
        return Optional.ofNullable(SecurityContextHolder.getContext().getAuthentication())
                .filter(Authentication::isAuthenticated)
                .map(Authentication::getPrincipal)
                .filter(CurrentUser.class::isInstance)
                .map(CurrentUser.class::cast);
    }

    /** 인증을 이미 거친 경로용. 사용자가 없으면 예외 */
    static CurrentUser require() {
        return find().orElseThrow(() -> new IllegalStateException("인증된 사용자가 없습니다"));
    }

    /** 지금 요청의 사용자 번호. 인증되지 않았으면 null */
    static Integer seq() {
        return find().map(CurrentUser::getUserSeq).orElse(null);
    }
}
