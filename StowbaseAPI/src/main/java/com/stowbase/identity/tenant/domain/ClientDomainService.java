package com.stowbase.identity.tenant.domain;

public interface ClientDomainService {

    String getDomain(int tenantSeq);

    String getDomainBackEnd(int tenantSeq);
}
