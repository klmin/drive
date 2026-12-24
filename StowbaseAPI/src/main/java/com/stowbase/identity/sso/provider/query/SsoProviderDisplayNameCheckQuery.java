package com.stowbase.identity.sso.provider.query;

import com.stowbase.identity.sso.provider.enums.SsoProviderScope;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class SsoProviderDisplayNameCheckQuery {
    private SsoProviderScope scope;
    private Integer tenantSeq;
    private String displayName;
    private Integer excludeSsoProviderSeq;
}
