package com.stowbase.identity.sso.protocol.jwt.service;

import com.stowbase.common.valid.StowbaseAssert;
import com.stowbase.identity.sso.protocol.data.SsoLoginConfigData;
import com.stowbase.identity.sso.protocol.data.SsoProtocolData;
import com.stowbase.identity.sso.protocol.jwt.converter.JwtConfigConverter;
import com.stowbase.identity.sso.protocol.jwt.data.SsoJwtConfigData;
import com.stowbase.identity.sso.protocol.jwt.exception.SsoProtocolJwtErrorCode;
import com.stowbase.identity.sso.protocol.jwt.repository.SsoJwtConfigQueryRepository;
import com.stowbase.identity.sso.protocol.query.SsoProtocolBySeqListQuery;
import com.stowbase.identity.sso.protocol.query.SsoProtocolFindQuery;
import com.stowbase.identity.sso.protocol.service.SsoProtocolFindService;
import com.stowbase.identity.sso.provider.enums.SsoProviderProtocolType;
import com.stowbase.identity.sso.provider.enums.SsoProviderScope;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SsoJwtConfigFindService implements SsoProtocolFindService {

    private final JwtConfigConverter jwtConfigConverter;
    private final SsoJwtConfigQueryRepository ssoJwtConfigQueryRepository;

    @Override
    public SsoProviderProtocolType supports() {
        return SsoProviderProtocolType.JWT;
    }

    @Override
    public SsoProtocolData findById(SsoProtocolFindQuery query) {
        var data = ssoJwtConfigQueryRepository.findById(query);
        StowbaseAssert.throwIfNull(data, SsoProtocolJwtErrorCode.JWT_CONFIG_NOT_FOUND);
        return data;
    }

    @Override
    public List<SsoProtocolData> findAllByProviderSeqList(SsoProtocolBySeqListQuery query) {
        return ssoJwtConfigQueryRepository.findAllByProviderSeqList(query).stream()
                .map(SsoProtocolData.class::cast)
                .toList();
    }

    public SsoJwtConfigData findByIssuer(String issuer) {
        return ssoJwtConfigQueryRepository.findByIssuer(issuer);
    }

    public SsoJwtConfigData findByIssuerAndScope(String issuer, SsoProviderScope scope) {
        return ssoJwtConfigQueryRepository.findByIssuerAndScope(issuer, scope);
    }

    @Override
    public SsoLoginConfigData findLoginConfig(SsoProtocolFindQuery query) {
        var data = ssoJwtConfigQueryRepository.findById(query);
        return jwtConfigConverter.toSsoLoginConfigData(data.getSsoProviderSeq(), data.getErrorRedirectUrl());
    }
}
