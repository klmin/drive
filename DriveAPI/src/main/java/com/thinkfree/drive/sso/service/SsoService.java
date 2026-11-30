package com.thinkfree.drive.sso.service;

import com.thinkfree.drive.sso.provider.data.SsoProviderDetailData;
import com.thinkfree.drive.sso.provider.enums.SsoProviderProtocolType;
import com.thinkfree.drive.sso.result.SsoAuthorizationStart;
import com.thinkfree.drive.sso.result.SsoCallbackResult;
import com.thinkfree.drive.sso.result.SsoSessionTokenResult;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;

public interface SsoService {

    SsoProviderProtocolType supports();
    SsoAuthorizationStart buildAuthorizationUrl(SsoProviderDetailData detail);

    /** @param browserSecret 로그인 시작 때 브라우저 쿠키에 둔 값 — 없거나 state 와 맞지 않으면 거절 */
    SsoCallbackResult handleCallback(String authResponse, String correlationId, String browserSecret);
    SsoSessionTokenResult resolveSessionToken(Claims claims, HttpServletRequest httpRequest);
    String redirectUrl();
    
}
