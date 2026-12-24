package com.stowbase.share.service.impl;

import com.stowbase.common.util.StringUtil;
import com.stowbase.identity.tenant.domain.ClientDomainService;
import com.stowbase.share.properties.ShareProperty;
import com.stowbase.share.service.ShareDomainService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DefaultShareDomainService implements ShareDomainService {

    private final ShareProperty shareProperty;
    private final ClientDomainService clientDomainService;

    @Override
    public String getLinkBaseUrl(int tenantSeq) {
        var domain = clientDomainService.getDomain(tenantSeq);
        return StringUtil.buildUrl(domain, shareProperty.contextPath(), "?t=");
    }
}
