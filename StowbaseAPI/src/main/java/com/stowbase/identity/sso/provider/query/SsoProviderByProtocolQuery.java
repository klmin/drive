package com.stowbase.identity.sso.provider.query;

import com.stowbase.identity.sso.provider.enums.SsoProviderProtocolType;
import com.stowbase.identity.sso.provider.enums.SsoProviderStatus;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class SsoProviderByProtocolQuery {
    private Integer tenantSeq;
    private SsoProviderProtocolType protocolType;
    private SsoProviderStatus status;
}
