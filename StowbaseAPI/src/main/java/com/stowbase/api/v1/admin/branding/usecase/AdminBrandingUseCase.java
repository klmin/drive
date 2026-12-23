package com.stowbase.api.v1.admin.branding.usecase;

import com.stowbase.api.v1.admin.branding.converter.AdminBrandingConverter;
import com.stowbase.api.v1.admin.branding.request.BrandingImageRequest;
import com.stowbase.api.v1.admin.branding.request.BrandingUpsertRequest;
import com.stowbase.api.v1.admin.branding.response.BrandingSettingResponse;
import com.stowbase.branding.enums.BrandingImageType;
import com.stowbase.branding.exception.BrandingErrorCode;
import com.stowbase.branding.result.BrandingImageResult;
import com.stowbase.branding.service.BrandingFindService;
import com.stowbase.branding.service.BrandingMetaService;
import com.stowbase.branding.service.BrandingService;
import com.stowbase.common.security.TenantContext;
import com.stowbase.common.valid.StowbaseAssert;
import com.stowbase.license.service.LicenseService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AdminBrandingUseCase {

    private final BrandingService brandingService;
    private final BrandingFindService brandingFindService;
    private final BrandingMetaService brandingMetaService;
    private final AdminBrandingConverter adminBrandingConverter;
    private final LicenseService licenseService;

    public BrandingSettingResponse get() {
        var data = brandingFindService.findMetaOrThrow(TenantContext.getOrThrow());
        return adminBrandingConverter.toResponse(data);
    }

    public void upsert(BrandingUpsertRequest request) {
        int tenantSeq = TenantContext.getOrThrow();
        StowbaseAssert.throwIfFalse(
                licenseService.isPaidWhiteLabel(tenantSeq), BrandingErrorCode.WHITE_LABEL_NOT_LICENSED);
        var dto = adminBrandingConverter.toUpsertDto(tenantSeq, request);
        brandingService.upsert(dto);
    }

    public BrandingImageResult getImage(BrandingImageType type, BrandingImageRequest request) {
        return brandingMetaService.getImage(TenantContext.getOrThrow(), type, request.source());
    }
}
