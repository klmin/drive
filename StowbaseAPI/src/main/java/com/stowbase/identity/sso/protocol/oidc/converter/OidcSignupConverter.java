package com.stowbase.identity.sso.protocol.oidc.converter;

import com.stowbase.identity.sso.identity.dto.UserSsoIdentitySaveDto;
import com.stowbase.identity.sso.protocol.oidc.dto.OidcSignupDto;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface OidcSignupConverter {

    UserSsoIdentitySaveDto toUserSsoIdentitySaveDto(OidcSignupDto dto, int userSeq);
}
