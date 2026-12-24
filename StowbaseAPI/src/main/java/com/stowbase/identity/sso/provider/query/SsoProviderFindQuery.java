package com.stowbase.identity.sso.provider.query;

import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class SsoProviderFindQuery {
    private Integer ssoProviderSeq;
}
