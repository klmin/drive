package com.stowbase.sso.provider.query;

import com.stowbase.sso.provider.enums.SsoProviderProtocolType;
import com.stowbase.sso.provider.enums.SsoProviderStatus;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class SsoProviderGlobalByProtocolQuery {
    private SsoProviderProtocolType protocolType;
    private SsoProviderStatus status;
}
