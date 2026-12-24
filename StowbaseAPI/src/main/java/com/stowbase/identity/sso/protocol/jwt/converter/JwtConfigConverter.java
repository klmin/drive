package com.stowbase.identity.sso.protocol.jwt.converter;

import com.stowbase.identity.sso.protocol.data.SsoLoginConfigData;
import com.stowbase.identity.sso.protocol.jwt.dto.SsoJwtConfigDto;
import com.stowbase.identity.sso.protocol.jwt.entity.SsoJwtConfig;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface JwtConfigConverter {
    SsoJwtConfig toUpsertJwtConfig(SsoJwtConfigDto.Upsert dto, int ssoProviderSeq);

    SsoLoginConfigData toSsoLoginConfigData(Integer ssoProviderSeq, String errorRedirectUrl);
}
