package com.stowbase.identity.sso.protocol.oidc.converter;

import com.stowbase.identity.sso.protocol.data.SsoLoginConfigData;
import com.stowbase.identity.sso.protocol.oidc.dto.SsoOidcConfigDto;
import com.stowbase.identity.sso.protocol.oidc.entity.SsoOidcConfig;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface OidcConfigConverter {

    SsoOidcConfig toUpsertOidcConfig(SsoOidcConfigDto.Upsert dto, int ssoProviderSeq);

    SsoLoginConfigData toSsoLoginConfigData(Integer ssoProviderSeq, String errorRedirectUrl);
}
