package com.stowbase.auth.model;


import com.stowbase.sso.provider.enums.SsoProviderProtocolType;

public record SsoSignupClaims
(
        SsoProviderProtocolType protocolType,
        int tenantSeq,
        int ssoProviderSeq,
        String subject,
        String email,
        String name
)
{}
