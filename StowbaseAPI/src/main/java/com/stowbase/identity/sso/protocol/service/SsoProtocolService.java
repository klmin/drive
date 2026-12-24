package com.stowbase.identity.sso.protocol.service;

import com.stowbase.identity.sso.protocol.dto.SsoProtocolUpsertDto;
import com.stowbase.identity.sso.provider.enums.SsoProviderProtocolType;
import java.util.List;

public interface SsoProtocolService {
    SsoProviderProtocolType supports();

    void upsert(int ssoProviderSeq, SsoProtocolUpsertDto dto);

    void deleteByProviders(List<Integer> ssoProviderSeqList);
}
