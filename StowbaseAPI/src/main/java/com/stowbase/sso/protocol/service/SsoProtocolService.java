package com.stowbase.sso.protocol.service;

import com.stowbase.sso.protocol.dto.SsoProtocolUpsertDto;
import com.stowbase.sso.provider.enums.SsoProviderProtocolType;
import java.util.List;

public interface SsoProtocolService {
    SsoProviderProtocolType supports();

    void upsert(int ssoProviderSeq, SsoProtocolUpsertDto dto);

    void deleteByProviders(List<Integer> ssoProviderSeqList);
}
