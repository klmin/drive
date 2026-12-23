package com.stowbase.sso.protocol.converter;

import com.stowbase.sso.protocol.jwt.query.SsoJwtConfigQuery;
import com.stowbase.sso.protocol.oidc.query.SsoOidcConfigQuery;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface SsoProtocolConverter {
    SsoOidcConfigQuery.Find toSsoOidcFindQuery(Integer ssoProviderSeq);

    SsoJwtConfigQuery.Find toSsoJwtFindQuery(Integer ssoProviderSeq);
}
