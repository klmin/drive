package com.stowbase.identity.setting.audit;

import com.stowbase.identity.superadmin.loginsetting.service.SuperAdminLoginSettingFindService;
import com.stowbase.identity.tenant.enums.LoginType;
import com.stowbase.identity.tenant.service.TenantFindService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class DefaultSettingAuditLookupService implements SettingAuditLookupService {

    private final TenantFindService tenantFindService;
    private final SuperAdminLoginSettingFindService superAdminLoginSettingFindService;

    @Override
    public LoginType findTenantLoginType(int tenantSeq) {
        return tenantFindService.findByTenantSeq(tenantSeq).getLoginType();
    }

    @Override
    public boolean isGlobalLoginEnforced() {
        var setting = superAdminLoginSettingFindService.find();
        return setting != null && Boolean.TRUE.equals(setting.isEnforced());
    }
}
