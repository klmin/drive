package com.stowbase.sso.protocol.service;

import com.stowbase.sso.protocol.data.SsoLoginConfigData;
import com.stowbase.sso.protocol.data.SsoProtocolData;
import com.stowbase.sso.protocol.query.SsoProtocolBySeqListQuery;
import com.stowbase.sso.protocol.query.SsoProtocolFindQuery;
import com.stowbase.sso.provider.enums.SsoProviderProtocolType;
import java.util.List;

public interface SsoProtocolFindService {
    SsoProviderProtocolType supports();

    SsoProtocolData findById(SsoProtocolFindQuery query);

    List<SsoProtocolData> findAllByProviderSeqList(SsoProtocolBySeqListQuery query);

    SsoLoginConfigData findLoginConfig(SsoProtocolFindQuery query);
}
