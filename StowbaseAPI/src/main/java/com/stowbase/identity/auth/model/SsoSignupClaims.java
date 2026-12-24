package com.stowbase.identity.auth.model;

import com.stowbase.identity.sso.provider.enums.SsoProviderProtocolType;

public record SsoSignupClaims(
        SsoProviderProtocolType protocolType,
        int tenantSeq,
        int ssoProviderSeq,
        String subject,
        String email,
        String name) {}
