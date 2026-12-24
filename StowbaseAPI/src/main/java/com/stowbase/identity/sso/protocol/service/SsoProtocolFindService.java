package com.stowbase.identity.sso.protocol.service;

import com.stowbase.identity.sso.protocol.data.SsoLoginConfigData;
import com.stowbase.identity.sso.protocol.data.SsoProtocolData;
import com.stowbase.identity.sso.protocol.query.SsoProtocolBySeqListQuery;
import com.stowbase.identity.sso.protocol.query.SsoProtocolFindQuery;
import com.stowbase.identity.sso.provider.enums.SsoProviderProtocolType;
import java.util.List;

public interface SsoProtocolFindService {
    SsoProviderProtocolType supports();

    SsoProtocolData findById(SsoProtocolFindQuery query);

    List<SsoProtocolData> findAllByProviderSeqList(SsoProtocolBySeqListQuery query);

    SsoLoginConfigData findLoginConfig(SsoProtocolFindQuery query);
}
