package com.stowbase.global.service;

public interface ClientDomainService {

    String getDomain(int tenantSeq);

    String getDomainBackEnd(int tenantSeq);
}
