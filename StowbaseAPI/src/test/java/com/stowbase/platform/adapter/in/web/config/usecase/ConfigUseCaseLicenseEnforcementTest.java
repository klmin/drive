package com.stowbase.platform.adapter.in.web.config.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.verifyNoInteractions;

import com.stowbase.common.security.TenantContext;
import com.stowbase.drive.share.setting.facade.ShareSettingFacade;
import com.stowbase.identity.tenant.service.TenantFindService;
import com.stowbase.platform.adapter.in.web.config.converter.ConfigResponseConverter;
import com.stowbase.platform.license.properties.LicenseEnforcementProperty;
import com.stowbase.platform.license.service.LicenseService;
import com.stowbase.platform.license.service.SeatLicenseService;
import com.stowbase.platform.systemconfig.service.SystemConfigFindService;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** 라이선스 검사 스위치(stowbase.license.enforcement-enabled) — 끄면 등록 여부와 상관없이 사용 가능 상태 */
@ExtendWith(MockitoExtension.class)
class ConfigUseCaseLicenseEnforcementTest {

    @Mock
    SystemConfigFindService systemConfigFindService;

    @Mock
    TenantFindService tenantFindService;

    @Mock
    ConfigResponseConverter configResponseConverter;

    @Mock
    ShareSettingFacade shareSettingFacade;

    @Mock
    LicenseService licenseService;

    @Mock
    SeatLicenseService seatLicenseService;

    private ConfigUseCase useCase(boolean enforcementEnabled) {
        return new ConfigUseCase(
                systemConfigFindService,
                tenantFindService,
                configResponseConverter,
                shareSettingFacade,
                licenseService,
                seatLicenseService,
                new LicenseEnforcementProperty(enforcementEnabled),
                null); // 문서 AI 설정 — 라이선스 경로에서 쓰지 않는다
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    @Test
    void 검사를_끄면_라이선스를_조회하지_않고_사용_가능_상태를_돌려준다() throws Exception {
        Map<String, Object> status = useCase(false).getLicenseStatus();

        assertThat(status)
                .containsEntry("state", true)
                .containsEntry("paidWhiteLabel", true)
                .containsEntry("enforcementDisabled", true);
        verifyNoInteractions(licenseService, seatLicenseService);
    }

    @Test
    void 검사를_켜면_미등록은_그대로_null_이다() throws Exception {
        TenantContext.set(1);
        given(licenseService.getLicense(1)).willReturn(null);

        assertThat(useCase(true).getLicenseStatus()).isNull();
        then(licenseService).should().getLicense(1);
    }
}
