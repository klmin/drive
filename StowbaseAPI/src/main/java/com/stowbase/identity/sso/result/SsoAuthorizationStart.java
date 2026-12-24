package com.stowbase.identity.sso.result;

/**
 * SSO 로그인 시작 결과.
 *
 * @param authorizationUrl IdP 로 보낼 주소
 * @param browserSecret    시작한 브라우저의 HttpOnly 쿠키에만 둘 비밀값 — 응답 본문·로그에 남기지 않는다
 */
public record SsoAuthorizationStart(String authorizationUrl, String browserSecret) {

    @Override
    public String toString() {
        return "SsoAuthorizationStart[authorizationUrl=" + authorizationUrl + ", browserSecret=***]";
    }
}
