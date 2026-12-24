package com.stowbase.identity.adapter.in.web.loginsetting.response;

import com.stowbase.common.annotation.StowbaseDateTimeFormat;
import com.stowbase.identity.sso.provider.enums.SsoProviderStatus;
import java.time.Instant;

public record OidcConfigResponse(
        int ssoProviderSeq,
        String displayName,
        SsoProviderStatus status,
        String issuerUrl,
        String clientId,
        String clientSecret,
        String scopes,
        Boolean allowIdpInitiated,
        @StowbaseDateTimeFormat Instant registerDate)
        implements SsoProtocolConfigResponse {}
