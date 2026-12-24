package com.stowbase.drive.share.setting.service;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.stowbase.identity.tenant.enums.TenantType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("새 테넌트의 공유 기본값")
class ShareSettingInitializerTest {

    private static final int TENANT = 7;

    private final ShareSettingService shareSettingService = mock(ShareSettingService.class);
    private final ShareSettingInitializer initializer = new ShareSettingInitializer(shareSettingService);

    @Test
    void 직접_관리하는_테넌트는_기본값만_넣는다() {
        initializer.initialize(TENANT, TenantType.SELF_MANAGED);

        verify(shareSettingService).initializeDefaultForTenant(TENANT);
        verifyNoMoreInteractions(shareSettingService);
    }

    @Test
    void 서비스가_관리하는_테넌트는_기본값을_넣은_뒤_공유를_끈다() {
        initializer.initialize(TENANT, TenantType.SYSTEM_MANAGED);

        var order = inOrder(shareSettingService);
        order.verify(shareSettingService).initializeDefaultForTenant(TENANT);
        order.verify(shareSettingService).upsertTenantShareOff(TENANT);
    }
}
