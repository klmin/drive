package com.stowbase.identity.sso.protocol.converter;

import com.stowbase.identity.sso.protocol.jwt.query.SsoJwtConfigQuery;
import com.stowbase.identity.sso.protocol.oidc.query.SsoOidcConfigQuery;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface SsoProtocolConverter {
    SsoOidcConfigQuery.Find toSsoOidcFindQuery(Integer ssoProviderSeq);

    SsoJwtConfigQuery.Find toSsoJwtFindQuery(Integer ssoProviderSeq);
}
