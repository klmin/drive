package com.thinkfree.drive.api.v1.auth.sso.request;

/**
 * OIDC 콜백 쿼리. 성공이면 {@code code}·{@code state}, IdP 가 거절·취소하면 {@code error}(+{@code state}) 로 돌아온다(OIDC Core §3.1.2.6).
 * 필수 검증을 여기서 하면 메서드 전에 400 JSON 으로 끝나 프론트로 돌아가지 못하고 바인딩 쿠키도 남는다 — 검증은 유스케이스에서 하고 항상 리다이렉트한다.
 */
public record SsoOidcCallbackRequest(
        String code,
        String state,
        String error
) {
}
