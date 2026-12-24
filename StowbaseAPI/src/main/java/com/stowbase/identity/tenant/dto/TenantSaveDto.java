package com.stowbase.identity.tenant.dto;

import com.stowbase.identity.tenant.enums.TenantType;
import com.stowbase.identity.tenant.enums.TenantUserMode;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class TenantSaveDto {
    private String tenantName;
    private String domain;
    private String subdomain;
    private Integer baseDomainSeq;
    private TenantType tenantType;
    private TenantUserMode userMode;
}
