package com.stowbase.global.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** 인증된 사용자를 가리키는 최소 정보 — 공통 코드(감사 컬럼·SQL 로그)가 사용자 모듈을 몰라도 되게 한다 */
public interface CurrentUser {

    Integer getUserSeq();

    /** 지금 요청의 사용자 번호. 인증되지 않았으면 null */
    static Integer seq() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null
                        && authentication.isAuthenticated()
                        && authentication.getPrincipal() instanceof CurrentUser user
                ? user.getUserSeq()
                : null;
    }
}
