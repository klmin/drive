package com.stowbase.drive.adapter.in.web.admin.systemconfig.controller;

import com.stowbase.common.config.externalapi.ExternalApi;
import com.stowbase.common.response.ApiResponse;
import com.stowbase.drive.adapter.in.web.admin.systemconfig.request.FileSizeLimitUpdateRequest;
import com.stowbase.drive.adapter.in.web.admin.systemconfig.response.FileSizeLimitResponse;
import com.stowbase.drive.adapter.in.web.admin.systemconfig.response.ShareExistsResponse;
import com.stowbase.drive.adapter.in.web.admin.systemconfig.response.StorageResponse;
import com.stowbase.drive.adapter.in.web.admin.systemconfig.usecase.AdminDriveSystemConfigUseCase;
import com.stowbase.identity.security.CustomUserDetails;
import com.stowbase.identity.tenant.policy.TenantFeature;
import com.stowbase.identity.tenant.policy.TenantRestriction;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admins/system-config")
@Tag(name = "Admin - System settings")
public class DriveSystemConfigController {

    private final AdminDriveSystemConfigUseCase adminDriveSystemConfigUseCase;

    @ExternalApi
    @Operation(
            summary = "Get storage configuration",
            description = "Returns information about the storage configured for this Stowbase installation.")
    @TenantRestriction(TenantFeature.STORAGE_INFO_VIEW)
    @GetMapping("/storage")
    public ResponseEntity<ApiResponse<StorageResponse>> getStorageInfo() {
        StorageResponse response = adminDriveSystemConfigUseCase.getStorageInfo();
        return ApiResponse.success(response);
    }

    @ExternalApi
    @Operation(
            summary = "Get tenant file size limit",
            description = "Returns the configured maximum size for an individual file upload in the current tenant.")
    @GetMapping("/file-size-limit")
    public ResponseEntity<ApiResponse<FileSizeLimitResponse>> getFileSizeLimit() {
        FileSizeLimitResponse response = adminDriveSystemConfigUseCase.getFileSizeLimit();
        return ApiResponse.success(response);
    }

    @ExternalApi
    @Operation(
            summary = "Set tenant file size limit",
            description = "Updates the maximum size allowed for an individual file upload in the current tenant.")
    @PutMapping("/file-size-limit")
    public ResponseEntity<ApiResponse<Void>> putFileSizeLimit(
            @AuthenticationPrincipal CustomUserDetails userDetails,
            @Valid @RequestBody FileSizeLimitUpdateRequest request) {
        adminDriveSystemConfigUseCase.putFileSizeLimit(request, userDetails.getUserSeq());
        return ApiResponse.success();
    }

    @ExternalApi
    @Operation(
            summary = "Check for existing shares",
            description = "Reports whether the current tenant has shared resources.")
    @GetMapping("/shares/exists")
    @TenantRestriction(TenantFeature.SHARE)
    public ResponseEntity<ApiResponse<ShareExistsResponse>> getShareExists() {
        var response = adminDriveSystemConfigUseCase.existsShare();
        return ApiResponse.success(response);
    }
}
