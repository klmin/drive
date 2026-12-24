package com.stowbase.drive.adapter.in.web.admin.systemconfig.usecase;

import com.stowbase.common.security.TenantContext;
import com.stowbase.common.util.MaskingUtils;
import com.stowbase.drive.adapter.in.web.admin.systemconfig.converter.DriveSystemConfigResponseConverter;
import com.stowbase.drive.adapter.in.web.admin.systemconfig.request.FileSizeLimitUpdateRequest;
import com.stowbase.drive.adapter.in.web.admin.systemconfig.response.FileSizeLimitResponse;
import com.stowbase.drive.adapter.in.web.admin.systemconfig.response.ShareExistsResponse;
import com.stowbase.drive.adapter.in.web.admin.systemconfig.response.StorageResponse;
import com.stowbase.drive.share.service.ShareFindService;
import com.stowbase.drive.storage.result.StorageDetailResult;
import com.stowbase.drive.storage.service.StorageService;
import com.stowbase.identity.tenant.policy.TenantFeature;
import com.stowbase.identity.tenant.policy.TenantFeatureRequired;
import com.stowbase.identity.tenant.policy.TenantPolicy;
import com.stowbase.platform.systemconfig.service.SystemConfigFindService;
import com.stowbase.platform.systemconfig.service.SystemConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 관리자 시스템 설정 중 drive 가 가진 것 — 저장소, 파일 크기 제한, 공유 여부 */
@Service
@RequiredArgsConstructor
public class AdminDriveSystemConfigUseCase {

    private final DriveSystemConfigResponseConverter responseConverter;
    private final SystemConfigService systemConfigService;
    private final SystemConfigFindService systemConfigFindService;
    private final StorageService storageService;
    private final ShareFindService shareFindService;
    private final TenantPolicy tenantPolicy;

    public StorageResponse getStorageInfo() {
        var storageDetailResult = storageService.getStorageInfo();
        if (!tenantPolicy.allows(TenantContext.getOrThrow(), TenantFeature.STORAGE_INFO_VIEW)) {
            storageDetailResult = new StorageDetailResult(
                    storageDetailResult.storageType(),
                    MaskingUtils.hideIfPresent(storageDetailResult.accessKey()),
                    MaskingUtils.hideIfPresent(storageDetailResult.secretKey()),
                    MaskingUtils.hideIfPresent(storageDetailResult.bucketName()),
                    MaskingUtils.hideIfPresent(storageDetailResult.region()),
                    MaskingUtils.hideIfPresent(storageDetailResult.endPoint()),
                    storageDetailResult.status());
        }
        return responseConverter.toStorageResponse(storageDetailResult);
    }

    public FileSizeLimitResponse getFileSizeLimit() {
        var dto = systemConfigFindService.findFileSizeLimitConfig(TenantContext.getOrThrow());
        return responseConverter.toFileSizeLimitResponse(dto);
    }

    public void putFileSizeLimit(FileSizeLimitUpdateRequest request, int requestUserSeq) {
        systemConfigService.upsertFileSizeLimit(
                TenantContext.getOrThrow(), requestUserSeq, request.maxFileUploadSize());
    }

    @TenantFeatureRequired(TenantFeature.SHARE)
    public ShareExistsResponse existsShare() {
        var exists = shareFindService.existsByTenant(TenantContext.getOrThrow());
        return new ShareExistsResponse(exists);
    }
}
