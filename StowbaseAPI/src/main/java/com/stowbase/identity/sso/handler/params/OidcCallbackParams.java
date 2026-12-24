package com.stowbase.identity.sso.handler.params;

import com.stowbase.identity.sso.handler.oidc.OidcBrowserBinding;

public record OidcCallbackParams(
        String code,
        String redirectUri,
        /** 로그인 시작 때 만든 값 — PKCE verifier 와 기대 nonce 를 여기서 계산한다 */
        OidcBrowserBinding binding)
        implements SsoCallbackParams {}
