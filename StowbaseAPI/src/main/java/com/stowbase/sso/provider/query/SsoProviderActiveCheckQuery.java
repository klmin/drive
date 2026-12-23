package com.stowbase.sso.provider.query;

import com.stowbase.sso.provider.enums.SsoProviderProtocolType;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class SsoProviderActiveCheckQuery {
    private Integer tenantSeq;
    private SsoProviderProtocolType protocolType;
}
