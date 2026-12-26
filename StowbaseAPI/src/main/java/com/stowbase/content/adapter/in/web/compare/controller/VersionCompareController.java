package com.stowbase.content.adapter.in.web.compare.controller;

import com.stowbase.common.response.ApiResponse;
import com.stowbase.content.adapter.in.web.compare.request.VersionCompareRequest;
import com.stowbase.content.adapter.in.web.compare.response.VersionCompareResponse;
import com.stowbase.content.adapter.in.web.compare.response.VersionSummaryResponse;
import com.stowbase.content.adapter.in.web.compare.usecase.VersionCompareUseCase;
import com.stowbase.drive.permission.aspect.annotation.CheckResourcePermission;
import com.stowbase.drive.permission.enums.SharePermissionType;
import com.stowbase.identity.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 버전 비교 — 이전 버전의 내용은 버전 다운로드처럼 다운로드 권한이 있어야 볼 수 있다 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/v1/resources/{resourceSeq}/versions/compare")
@Tag(name = "Versions")
public class VersionCompareController {

    private final VersionCompareUseCase versionCompareUseCase;

    @Operation(
            summary = "Compare two file versions",
            description =
                    "Extracts the text of both versions and returns the parts that differ. Excel files are compared by cell. Images and formatting are not compared.")
    @GetMapping
    @CheckResourcePermission(SharePermissionType.VIEW)
    @CheckResourcePermission(SharePermissionType.DOWNLOAD)
    public ResponseEntity<ApiResponse<VersionCompareResponse>> compare(
            @Valid VersionCompareRequest request, @AuthenticationPrincipal CustomUserDetails details) {
        return ApiResponse.success(VersionCompareResponse.from(versionCompareUseCase.compare(
                request.resourceSeq(), request.ss(), request.from(), request.to(), details.getUserSeq())));
    }

    @Operation(
            summary = "Summarize changes between two file versions",
            description =
                    "Compares the text of both versions and summarizes the parts that differ with the configured AI model. Only the changed parts are sent to the model. The summary is not stored.")
    @PostMapping("/summary")
    @CheckResourcePermission(SharePermissionType.VIEW)
    @CheckResourcePermission(SharePermissionType.DOWNLOAD)
    public ResponseEntity<ApiResponse<VersionSummaryResponse>> summarize(
            @Valid VersionCompareRequest request, @AuthenticationPrincipal CustomUserDetails details) {
        return ApiResponse.success(VersionSummaryResponse.from(versionCompareUseCase.summarize(
                request.resourceSeq(), request.ss(), request.from(), request.to(), details.getUserSeq())));
    }
}
