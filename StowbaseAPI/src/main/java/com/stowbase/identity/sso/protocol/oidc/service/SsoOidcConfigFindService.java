package com.stowbase.identity.sso.protocol.oidc.service;

import com.stowbase.common.valid.StowbaseAssert;
import com.stowbase.identity.sso.protocol.data.SsoLoginConfigData;
import com.stowbase.identity.sso.protocol.data.SsoProtocolData;
import com.stowbase.identity.sso.protocol.oidc.converter.OidcConfigConverter;
import com.stowbase.identity.sso.protocol.oidc.exception.SsoProtocolOidcErrorCode;
import com.stowbase.identity.sso.protocol.oidc.repository.SsoOidcConfigQueryRepository;
import com.stowbase.identity.sso.protocol.query.SsoProtocolBySeqListQuery;
import com.stowbase.identity.sso.protocol.query.SsoProtocolFindQuery;
import com.stowbase.identity.sso.protocol.service.SsoProtocolFindService;
import com.stowbase.identity.sso.provider.enums.SsoProviderProtocolType;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
        return ssoOidcConfigQueryRepository.findAllByProviderSeqList(query).stream()
                .map(SsoProtocolData.class::cast)
                .toList();
    }

    @Override
    public SsoLoginConfigData findLoginConfig(SsoProtocolFindQuery query) {
        var data = ssoOidcConfigQueryRepository.findById(query);
        return oidcConfigConverter.toSsoLoginConfigData(data.getSsoProviderSeq(), null);
    }
}
