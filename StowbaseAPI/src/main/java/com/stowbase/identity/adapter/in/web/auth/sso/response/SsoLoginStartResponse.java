package com.stowbase.identity.adapter.in.web.auth.sso.response;

/**
 * SSO 로그인 시작 응답 — 성공이면 IdP 로, 실패면 콜백과 같이 오류 세션 토큰을 들고 프론트로 보낸다.
 * 로그인 시작도 브라우저의 최상위 이동이라, JSON 오류를 응답하면 사용자는 그 화면에 멈춘다.
 *
 * @param redirectUrl   보낼 주소(IdP 인가 주소 또는 프론트 SSO 콜백 화면)
 * @param browserSecret 성공일 때만 — 바인딩 쿠키 값. 응답 본문·로그에 남기지 않는다
 * @param sessionToken  실패일 때만 — 오류 세션 토큰(콜백의 세션 토큰 쿠키와 같은 자리)
 */
public record SsoLoginStartResponse(String redirectUrl, String browserSecret, String sessionToken) {

    public static SsoLoginStartResponse toIdp(String authorizationUrl, String browserSecret) {
        return new SsoLoginStartResponse(authorizationUrl, browserSecret, null);
    }

    public static SsoLoginStartResponse failed(String frontendUrl, String errorToken) {
        return new SsoLoginStartResponse(frontendUrl, null, errorToken);
    }

    @Override
    public String toString() {
        return "SsoLoginStartResponse[redirectUrl=" + redirectUrl
                + ", browserSecret=" + (browserSecret == null ? "null" : "***")
                + ", sessionToken=" + (sessionToken == null ? "null" : "***") + "]";
    }
}
