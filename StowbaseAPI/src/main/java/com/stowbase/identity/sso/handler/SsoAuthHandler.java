package com.stowbase.identity.sso.handler;

import com.stowbase.identity.sso.handler.oidc.OidcBrowserBinding;
import com.stowbase.identity.sso.handler.params.SsoCallbackParams;
import com.stowbase.identity.sso.model.SsoUserInfo;
import com.stowbase.identity.sso.protocol.data.SsoProtocolData;
import com.stowbase.identity.sso.provider.data.SsoProviderData;
import com.stowbase.identity.sso.provider.enums.SsoProviderProtocolType;

public interface SsoAuthHandler {

    SsoProviderProtocolType supports();
    /** @param binding 로그인을 시작한 브라우저에 묶인 값 — nonce·PKCE challenge 를 여기서 계산한다 */
    String buildAuthorizationUrl(
            SsoProtocolData ssoProtocolData, String state, String redirectUri, OidcBrowserBinding binding);

    String callbackPath();

    SsoUserInfo handleCallback(SsoProviderData provider, SsoProtocolData config, SsoCallbackParams params);
}
