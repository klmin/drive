package com.stowbase.identity.sso.provider.query;

import com.stowbase.identity.sso.provider.enums.SsoProviderProtocolType;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class SsoProviderActiveCheckQuery {
    private Integer tenantSeq;
    private SsoProviderProtocolType protocolType;
}
