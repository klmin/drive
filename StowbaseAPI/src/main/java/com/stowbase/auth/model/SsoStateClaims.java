package com.thinkfree.drive.auth.model;


public record SsoStateClaims
(
        Integer ssoProviderSeq,
        Integer tenantSeq,
        /** 로그인을 시작한 브라우저의 쿠키 비밀값 해시 — 콜백에서 쿠키와 비교 */
        String browserBindingHash
)
{}
