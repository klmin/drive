package com.stowbase.api.v1.common.loginsetting.response;

import com.stowbase.sso.protocol.jwt.enums.KeySourceType;
import com.stowbase.sso.provider.enums.SsoProviderStatus;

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
