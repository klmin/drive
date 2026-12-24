package com.stowbase.drive.share.setting.service;

import com.stowbase.identity.tenant.enums.TenantType;
import com.stowbase.identity.tenant.initialize.TenantDataInitializer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class ShareSettingInitializer implements TenantDataInitializer {

    private final ShareSettingService shareSettingService;

    @Override
    public void initialize(int tenantSeq, TenantType tenantType) {
        shareSettingService.initializeDefaultForTenant(tenantSeq);
        if (tenantType == TenantType.SYSTEM_MANAGED) {
            // 관리자 공유 off 와 같은 저장 — 새 테넌트라 정리할 공유 없음
            shareSettingService.upsertTenantShareOff(tenantSeq);
        }
    }
}
