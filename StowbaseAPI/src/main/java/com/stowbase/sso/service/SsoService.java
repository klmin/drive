package com.stowbase.sso.service;

import com.stowbase.sso.provider.data.SsoProviderDetailData;
import com.stowbase.sso.provider.enums.SsoProviderProtocolType;
import com.stowbase.sso.result.SsoAuthorizationStart;
import com.stowbase.sso.result.SsoCallbackResult;
import com.stowbase.sso.result.SsoSessionTokenResult;
import io.jsonwebtoken.Claims;

public interface SsoService {

    SsoProviderProtocolType supports();

    SsoAuthorizationStart buildAuthorizationUrl(SsoProviderDetailData detail);

    /** @param browserSecret 로그인 시작 때 브라우저 쿠키에 둔 값 — 없거나 state 와 맞지 않으면 거절 */
    SsoCallbackResult handleCallback(String authResponse, String correlationId, String browserSecret);

    SsoSessionTokenResult resolveSessionToken(Claims claims);

    String redirectUrl();
}
