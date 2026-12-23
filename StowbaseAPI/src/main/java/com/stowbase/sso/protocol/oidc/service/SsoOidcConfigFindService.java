package com.stowbase.sso.protocol.oidc.service;

import com.stowbase.sso.protocol.data.SsoLoginConfigData;
import com.stowbase.sso.protocol.data.SsoProtocolData;
import com.stowbase.sso.protocol.oidc.converter.OidcConfigConverter;
import com.stowbase.sso.protocol.oidc.exception.SsoProtocolOidcErrorCode;
import com.stowbase.sso.protocol.oidc.repository.SsoOidcConfigQueryRepository;
import com.stowbase.sso.protocol.query.SsoProtocolBySeqListQuery;
import com.stowbase.sso.protocol.query.SsoProtocolFindQuery;
import com.stowbase.sso.protocol.service.SsoProtocolFindService;
import com.stowbase.sso.provider.enums.SsoProviderProtocolType;
import com.stowbase.valid.StowbaseAssert;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SsoOidcConfigFindService implements SsoProtocolFindService {
    
    private final OidcConfigConverter oidcConfigConverter;
    private final SsoOidcConfigQueryRepository ssoOidcConfigQueryRepository;

    @Override
    public SsoProviderProtocolType supports() {
        return SsoProviderProtocolType.OIDC;
    }

    @Override
    public SsoProtocolData findById(SsoProtocolFindQuery query) {
        var data = ssoOidcConfigQueryRepository.findById(query);
        StowbaseAssert.throwIfNull(data, SsoProtocolOidcErrorCode.OIDC_CONFIG_NOT_FOUND);
        return data;
    }

    @Override
    public List<SsoProtocolData> findAllByProviderSeqList(SsoProtocolBySeqListQuery query) {
        return ssoOidcConfigQueryRepository.findAllByProviderSeqList(query)
                .stream()
                .map(SsoProtocolData.class::cast)
                .toList();
    }
    
    @Override
    public SsoLoginConfigData findLoginConfig(SsoProtocolFindQuery query) {
        var data = ssoOidcConfigQueryRepository.findById(query);
        return oidcConfigConverter.toSsoLoginConfigData(data.getSsoProviderSeq(), null);
    }
}
