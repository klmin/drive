package com.stowbase.identity.adapter.in.web.auth.sso.converter;

import com.stowbase.identity.adapter.in.web.auth.sso.request.SsoSignupRequest;
import com.stowbase.identity.auth.model.SsoSignupClaims;
import com.stowbase.identity.sso.protocol.oidc.dto.OidcSignupDto;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface SsoRequestConverter {

    @Mapping(target = "requestEmail", source = "request.e")
    @Mapping(target = "requestName", source = "request.n")
    OidcSignupDto toOidcSignupDto(SsoSignupClaims claims, SsoSignupRequest request);
}
