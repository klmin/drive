package com.stowbase.drive.cleanup;

import com.stowbase.drive.share.setting.service.ShareSettingService;
import com.stowbase.identity.tenant.cleanup.TenantDataCleaner;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class DriveTenantDataCleaner implements TenantDataCleaner {

    private final ShareSettingService shareSettingService;

    @Override
    public void deleteByTenant(int tenantSeq) {
        shareSettingService.deleteByTenant(tenantSeq);
    }
}
