package com.stowbase.api.v1.admin.accessrestriction.usecase;

import com.stowbase.accessrestriction.service.AccessAllowedIpService;
import com.stowbase.api.v1.admin.accessrestriction.request.AllowedIpsUpdateRequest;
import com.stowbase.audit.aspect.annotation.AuditLog;
import com.stowbase.common.security.TenantContext;
import com.stowbase.platform.systemconfig.audit.SettingAuditService;
import com.stowbase.tenant.policy.TenantFeature;
import com.stowbase.tenant.policy.TenantFeatureRequired;
import com.stowbase.user.enums.RoleType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AccessAllowedIpUseCase {

    private final AccessAllowedIpService accessAllowedIpService;
    private final SettingAuditService settingAuditService;

    @AuditLog
    @TenantFeatureRequired(TenantFeature.ACCESS_RESTRICTION)
    public void putAllowedIps(AllowedIpsUpdateRequest request, Integer requestUserSeq) {
        Integer tenantSeq = TenantContext.getOrThrow();
        var beforeIps = accessAllowedIpService.findAllIpCidrs(tenantSeq, RoleType.USER);

        accessAllowedIpService.replaceAllowedIps(tenantSeq, RoleType.USER, requestUserSeq, request.ips());

        settingAuditService.recordAllowedIpChangeIfNeeded(tenantSeq, beforeIps, request.ips());
    }
}
