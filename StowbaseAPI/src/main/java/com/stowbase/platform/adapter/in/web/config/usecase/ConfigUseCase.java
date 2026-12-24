package com.stowbase.platform.adapter.in.web.config.usecase;

import com.hancom.weboffice.common.license.exception.LicenseValidatorException;
import com.stowbase.common.security.TenantContext;
import com.stowbase.platform.adapter.in.web.config.converter.ConfigResponseConverter;
import com.stowbase.platform.adapter.in.web.config.response.FileSizeLimitResponse;
import com.stowbase.platform.adapter.in.web.config.response.OfficeResponse;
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
    private final ConfigResponseConverter configResponseConverter;
    private final LicenseService licenseService;
    private final SeatLicenseService seatLicenseService;
    private final LicenseEnforcementProperty licenseEnforcementProperty;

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
