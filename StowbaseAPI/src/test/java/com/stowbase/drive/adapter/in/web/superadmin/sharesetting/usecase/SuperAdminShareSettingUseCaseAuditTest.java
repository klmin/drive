package com.stowbase.drive.adapter.in.web.superadmin.sharesetting.usecase;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

import com.stowbase.common.AuditMockTest;
import com.stowbase.drive.adapter.in.web.superadmin.sharesetting.converter.SuperAdminShareSettingRequestConverter;
import com.stowbase.drive.adapter.in.web.superadmin.sharesetting.request.SuperAdminShareSettingSaveRequest;
import com.stowbase.drive.cleanup.share.global.service.GlobalShareReconcileService;
import com.stowbase.drive.share.setting.data.ShareSettingData;
import com.stowbase.drive.share.setting.facade.ShareSettingFacade;
import com.stowbase.drive.share.setting.service.ShareSettingFindService;
import com.stowbase.drive.share.setting.service.ShareSettingService;
import com.stowbase.identity.setting.audit.SettingAuditService;
import com.stowbase.identity.tenant.service.TenantFindService;
import com.stowbase.platform.systemconfig.service.SystemConfigFindService;
import com.stowbase.platform.systemconfig.service.SystemConfigService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;

/**
 * SuperAdminShareSettingUseCase가 <b>SettingAuditService를 어떤 인자로 호출하는지</b>를 검증한다.
 * SETTING_UPDATE의 테넌트별 fan-out 내용은 {@code DefaultSettingAuditServiceTest}에서 검증한다.
 */
@DisplayName("SuperAdminShareSettingUseCase 감사 로그 기록 흐름 테스트")
class SuperAdminShareSettingUseCaseAuditTest extends AuditMockTest {

    @Mock
    private ShareSettingFindService shareSettingFindService;

    @Mock
    private ShareSettingService shareSettingService;

    @Mock
    private ShareSettingFacade shareSettingFacade;

    @Mock
    private SystemConfigFindService systemConfigFindService;

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private TenantFindService tenantFindService;

    @Mock
    private GlobalShareReconcileService globalShareReconcileService;

    @Mock
    private SuperAdminShareSettingRequestConverter requestConverter;

    @Mock
    private SettingAuditService settingAuditService;

    @InjectMocks
    private SuperAdminShareSettingUseCase superAdminShareSettingUseCase;

    @Test
    @DisplayName("upsert - 전역 공유정책 강제 GLOBAL→TENANT(off)로 바뀌면 변경 전/후 값으로 recordGlobalSharePolicyChangeIfNeeded를 호출한다")
    void upsert_globalSharePolicyOff_recordsSettingUpdate() {
        given(shareSettingFindService.findGlobal())
                .willReturn(new ShareSettingData(
                        1, null, true, true, true, true, true, null, null, null, null)); // 변경 전: 전체 적용

        // e=false → 전체 적용 해제(GLOBAL→TENANT)
        var request = new SuperAdminShareSettingSaveRequest(false, null, null, null, null, null);

        superAdminShareSettingUseCase.upsert(request);

        verify(settingAuditService).recordGlobalSharePolicyChangeIfNeeded(true, false);
    }
}
