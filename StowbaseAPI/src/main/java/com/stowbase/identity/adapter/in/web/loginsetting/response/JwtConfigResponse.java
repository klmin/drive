package com.stowbase.identity.adapter.in.web.loginsetting.response;

import com.stowbase.identity.sso.protocol.jwt.enums.KeySourceType;
import com.stowbase.identity.sso.provider.enums.SsoProviderStatus;

public record JwtConfigResponse(
        int ssoProviderSeq,
        String displayName,
        SsoProviderStatus status,
        String issuer,
        String audience,
        KeySourceType keySourceType,
        String publicKey,
        String jwksUri,
        String emailClaimName,
        String errorRedirectUrl)
        implements SsoProtocolConfigResponse {}
