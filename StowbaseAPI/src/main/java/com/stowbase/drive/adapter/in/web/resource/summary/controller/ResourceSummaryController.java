package com.stowbase.drive.adapter.in.web.resource.summary.controller;

import com.stowbase.common.response.ApiResponse;
import com.stowbase.drive.adapter.in.web.resource.summary.request.ResourceSummaryRequest;
import com.stowbase.drive.adapter.in.web.resource.summary.response.ResourceSummaryResponse;
import com.stowbase.drive.adapter.in.web.resource.summary.usecase.ResourceSummaryUseCase;
import com.stowbase.drive.permission.aspect.annotation.CheckResourcePermission;
import com.stowbase.drive.permission.enums.SharePermissionType;
import com.stowbase.identity.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 파일 AI 요약 — 권한은 보기. 요약을 만들면 파일 본문이 외부 AI API 로 나가므로 테넌트가 켠 경우에만 동작한다 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/v1/resources/{resourceSeq}/summary")
@Tag(name = "AI Summary")
public class ResourceSummaryController {

    private final ResourceSummaryUseCase resourceSummaryUseCase;

    @Operation(
            summary = "Get a file's AI summary",
            description =
                    "Returns the stored summary of the file's current content, or the reason a summary is not available. Does not create one.")
    @GetMapping
    @CheckResourcePermission(SharePermissionType.VIEW)
    public ResponseEntity<ApiResponse<ResourceSummaryResponse>> find(
            ResourceSummaryRequest request, @AuthenticationPrincipal CustomUserDetails details) {
        return ApiResponse.success(ResourceSummaryResponse.from(
                resourceSummaryUseCase.find(request.resourceSeq(), request.ss(), details.getUserSeq())));
    }

    @Operation(
            summary = "Create a file's AI summary",
            description =
                    "Summarizes the file's current content with the configured AI model and stores it per version. Returns the stored summary if one already exists.")
    @PostMapping
    @CheckResourcePermission(SharePermissionType.VIEW)
    public ResponseEntity<ApiResponse<ResourceSummaryResponse>> generate(
            ResourceSummaryRequest request, @AuthenticationPrincipal CustomUserDetails details) {
        return ApiResponse.success(ResourceSummaryResponse.from(
                resourceSummaryUseCase.generate(request.resourceSeq(), request.ss(), details.getUserSeq())));
    }
}
