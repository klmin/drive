package com.stowbase.platform.adapter.in.web.config.usecase;

import com.hancom.weboffice.common.license.exception.LicenseValidatorException;
import com.stowbase.common.security.TenantContext;
import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.drive.share.setting.facade.ShareSettingFacade;
import com.stowbase.identity.tenant.service.TenantFindService;
import com.stowbase.platform.adapter.in.web.config.converter.ConfigResponseConverter;
import com.stowbase.platform.adapter.in.web.config.response.ClientConfigResponse;
import com.stowbase.platform.adapter.in.web.config.response.FileSizeLimitResponse;
import com.stowbase.platform.adapter.in.web.config.response.OfficeResponse;
import com.stowbase.platform.adapter.in.web.config.response.TenantConfigResponse;
import com.stowbase.platform.license.Constants;
import com.stowbase.platform.license.properties.LicenseEnforcementProperty;
import com.stowbase.platform.license.service.LicenseService;
import com.stowbase.platform.license.service.SeatLicenseService;
import com.stowbase.platform.systemconfig.service.SystemConfigFindService;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ConfigUseCase {

    private final SystemConfigFindService systemConfigFindService;
    private final TenantFindService tenantFindService;
    private final ConfigResponseConverter configResponseConverter;
    private final ShareSettingFacade shareSettingFacade;
    private final LicenseService licenseService;
    private final SeatLicenseService seatLicenseService;
    private final LicenseEnforcementProperty licenseEnforcementProperty;
    private final DocumentAiProperty documentAiProperty;

    /** 라이선스 검사를 끈 서버의 상태 응답 — 프론트가 로그인을 막지 않고 배너도 띄우지 않는다 */
    static final Map<String, Object> LICENSE_ENFORCEMENT_DISABLED_STATUS =
            Map.of("state", true, "paidWhiteLabel", true, "enforcementDisabled", true);

    public FileSizeLimitResponse getFileSizeLimit() {
        var dto = systemConfigFindService.findFileSizeLimitConfig(TenantContext.getOrThrow());
        return configResponseConverter.toFileSizeLimitResponse(dto);
    }

    public OfficeResponse getOfficeConfig() {
        var dto = systemConfigFindService.findOfficeConfig(TenantContext.getOrThrow());
        return configResponseConverter.toOfficeResponse(dto);
    }

    public ClientConfigResponse getClientConfig() {
        int tenantSeq = TenantContext.getOrThrow();
        // 슈퍼어드민 전체적용 중이면 글로벌 shareStatus, 아니면 테넌트 shareStatus 반환
        boolean shareStatus = shareSettingFacade.resolve(tenantSeq).shareEnabled();
        var dto = systemConfigFindService.findClientConfig(tenantSeq, shareStatus);
        int tenantCount = tenantFindService.countActiveSelfManagedTenants();
        boolean documentAiStatus =
                documentAiProperty.embedding().isConfigured() && systemConfigFindService.isDocumentAiEnabled(tenantSeq);
        boolean assistantSearchStatus =
                documentAiStatus && documentAiProperty.assistant().search().enabled();
        return configResponseConverter.toClientConfigResponse(
                dto, tenantCount, documentAiStatus, assistantSearchStatus);
    }

    /** 요청 테넌트의 유형·사용자 모드 — 화면의 버튼 on/off 용(거부 판정은 TenantPolicy) */
    public TenantConfigResponse getTenantConfig() {
        var tenant = tenantFindService.findByTenantSeq(TenantContext.getOrThrow());
        return new TenantConfigResponse(tenant.getTenantType(), tenant.getUserMode());
    }

    /**
     * 라이선스 상태(화면 표시용). 등록된 라이선스가 없으면 null — 응답 매핑(404·400·500)은 컨트롤러가 한다.
     * {@code LicenseException}(런타임)은 그대로 던진다.
     */
    public Map<String, Object> getLicenseStatus() throws LicenseValidatorException {
        if (!licenseEnforcementProperty.enforcementEnabled()) {
            return LICENSE_ENFORCEMENT_DISABLED_STATUS;
        }
        int tenantSeq = TenantContext.getOrThrow();
        Map<String, Object> licenseMap = licenseService.getLicense(tenantSeq);
        if (licenseMap == null) {
            return null;
        }

        Map<String, Object> licenseStateMap = null;

        if (licenseMap.get("LICENSE_TYPE").equals(Constants.LICENSE.LICENSE_TYPE_SEAT)) {
            licenseStateMap = seatLicenseService.getLicenseStateMap(tenantSeq);
        } else {
            licenseStateMap = licenseService.getLicenseStateMap(tenantSeq);
        }

        // 화면 표시용 라이선스 데이터 변환 및 추가
        int currentActiverUserNum = seatLicenseService.getCurrentActiveUserNum(tenantSeq);
        return licenseService.convertLicenseForDisplay(licenseStateMap, currentActiverUserNum);
    }
}
