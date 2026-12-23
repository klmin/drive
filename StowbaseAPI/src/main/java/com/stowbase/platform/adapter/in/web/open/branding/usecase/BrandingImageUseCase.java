package com.stowbase.platform.adapter.in.web.open.branding.usecase;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.security.TenantContext;
import com.stowbase.platform.adapter.in.web.open.branding.converter.BrandingImageResponseConverter;
import com.stowbase.platform.adapter.in.web.open.branding.response.BrandingImageResponse;
import com.stowbase.platform.branding.data.BrandingMetaData;
import com.stowbase.platform.branding.enums.BrandingImageSource;
import com.stowbase.platform.branding.enums.BrandingImageType;
import com.stowbase.platform.branding.exception.BrandingErrorCode;
import com.stowbase.platform.branding.service.BrandingFindService;
import com.stowbase.platform.branding.service.BrandingMetaService;
import com.stowbase.platform.license.service.LicenseService;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class BrandingImageUseCase {

    /** 같은 이미지라도 내보내는 형식·헤더나 기본 이미지가 바뀌면 올린다 — 브라우저가 캐시한 예전 응답이 304 로 되살아나지 않게 */
    private static final int RESPONSE_VERSION = 3;

    private static final String DEFAULT_ETAG = "\"default_v" + RESPONSE_VERSION + "\"";

    private final BrandingImageResponseConverter brandingImageResponseConverter;
    private final BrandingFindService brandingFindService;
    private final BrandingMetaService brandingMetaService;
    private final LicenseService licenseService;

    /**
     * 테넌트가 특정되지 않은 요청(슈퍼어드민 포털 등, {@code SecurityPaths.TENANT_OPTIONAL})은 TenantContext 가 비어 있다 —
     * 테넌트 브랜딩이 없으므로 클래스패스 기본 이미지를 기본 ETag 로 돌려준다.
     */
    public BrandingImageResponse getImage(BrandingImageType type, String ifNoneMatch) {

        Integer tenantSeq = TenantContext.get();
        if (tenantSeq == null) {
            if (DEFAULT_ETAG.equals(ifNoneMatch)) {
                return BrandingImageResponse.notModified(DEFAULT_ETAG);
            }
            return brandingImageResponseConverter.toBrandingImageResponse(
                    brandingMetaService.getDefaultImage(type), DEFAULT_ETAG);
        }

        try {

            var meta = brandingFindService.findMetaOrThrow(tenantSeq);
            var eTag = toETag(meta, licenseService.isPaidWhiteLabel(tenantSeq));

            if (eTag.equals(ifNoneMatch)) {
                return BrandingImageResponse.notModified(eTag);
            }
            var source = meta.isUseDefault() ? BrandingImageSource.DEFAULT : BrandingImageSource.CUSTOM;
            var result = brandingMetaService.getImage(tenantSeq, type, source);

            return brandingImageResponseConverter.toBrandingImageResponse(result, eTag);

        } catch (ApiRuntimeException e) {
            if (e.getCode() != BrandingErrorCode.BRANDING_NOT_FOUND) {
                throw e;
            }
            if (DEFAULT_ETAG.equals(ifNoneMatch)) {
                return BrandingImageResponse.notModified(DEFAULT_ETAG);
            }

            var result = brandingMetaService.getImage(tenantSeq, type, BrandingImageSource.DEFAULT);
            return brandingImageResponseConverter.toBrandingImageResponse(result, DEFAULT_ETAG);
        }
    }

    private String toETag(BrandingMetaData data, boolean isWhiteLabel) {
        Instant base = data.getUpdateDate() != null ? data.getUpdateDate() : data.getRegisterDate();
        long millis = base != null ? base.toEpochMilli() : 0L;
        return "\"" + millis + "_" + (isWhiteLabel ? 1 : 0) + "_v" + RESPONSE_VERSION + "\"";
    }
}
