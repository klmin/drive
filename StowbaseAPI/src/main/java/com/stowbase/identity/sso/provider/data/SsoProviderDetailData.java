package com.stowbase.identity.sso.provider.data;

import com.stowbase.identity.sso.protocol.data.SsoProtocolData;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class SsoProviderDetailData {
    private SsoProviderData ssoProviderData;
    private SsoProtocolData ssoProtocolData;
}
