package com.stowbase.sso.protocol.factory;

import com.stowbase.global.exception.ApiRuntimeException;
import com.stowbase.sso.protocol.converter.SsoProtocolConverter;
import com.stowbase.sso.protocol.exception.SsoProtocolErrorCode;
import com.stowbase.sso.protocol.query.SsoProtocolFindQuery;
import com.stowbase.sso.provider.enums.SsoProviderProtocolType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SsoProtocolQueryFactory {
    
    private final SsoProtocolConverter ssoProtocolConverter;
    
    public SsoProtocolFindQuery createFindQuery(int ssoProviderSeq, SsoProviderProtocolType ssoProviderProtocolType){
        return switch (ssoProviderProtocolType){
            case OIDC -> ssoProtocolConverter.toSsoOidcFindQuery(ssoProviderSeq);
            case JWT -> ssoProtocolConverter.toSsoJwtFindQuery(ssoProviderSeq);
            case SAML -> throw ApiRuntimeException.type(SsoProtocolErrorCode.UNSUPPORTED_PROTOCOL);
        };
    }
}
