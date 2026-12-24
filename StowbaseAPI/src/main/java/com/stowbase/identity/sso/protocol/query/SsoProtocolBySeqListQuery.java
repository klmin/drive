package com.stowbase.identity.sso.protocol.query;

import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class SsoProtocolBySeqListQuery {
    private List<Integer> ssoProviderSeqList;
}
