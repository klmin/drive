package com.stowbase.sso.provider.data;

import com.stowbase.sso.protocol.data.SsoProtocolData;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class SsoProviderDetailData {
    private SsoProviderData ssoProviderData;
    private SsoProtocolData ssoProtocolData;
}
