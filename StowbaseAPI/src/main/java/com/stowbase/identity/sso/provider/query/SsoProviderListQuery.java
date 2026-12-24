package com.stowbase.identity.sso.provider.query;

import com.stowbase.common.page.query.CursorPaginationQuery;
import com.stowbase.identity.sso.provider.enums.SsoProviderProtocolType;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class SsoProviderListQuery {
    private CursorPaginationQuery page;
    private Integer tenantSeq;
    private SsoProviderProtocolType protocolType;
}
