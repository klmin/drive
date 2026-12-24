package com.stowbase.api.v1.common.loginsetting.response;

import com.stowbase.common.annotation.StowbaseDateTimeFormat;
import com.stowbase.sso.provider.enums.SsoProviderStatus;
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
