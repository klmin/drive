package com.stowbase.identity.sso.protocol.oidc.dto;

import com.stowbase.identity.signup.dto.SignupDto;

public record OidcSignupDto(
        String email,
        String name,
        int tenantSeq,
        int ssoProviderSeq,
        String subject,
        String requestEmail,
        String requestName)
        implements SignupDto {}
