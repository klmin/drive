package com.stowbase.drive.adapter.in.web.resource.similar.controller;

import com.stowbase.common.response.ApiResponse;
import com.stowbase.drive.adapter.in.web.resource.similar.request.ResourceSimilarRequest;
import com.stowbase.drive.adapter.in.web.resource.similar.response.ResourceSimilarResponse;
import com.stowbase.drive.adapter.in.web.resource.similar.usecase.ResourceSimilarUseCase;
import com.stowbase.drive.permission.aspect.annotation.CheckResourcePermission;
import com.stowbase.drive.permission.enums.SharePermissionType;
import com.stowbase.identity.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 유사 문서 — 권한은 기준 파일 보기. 결과는 요청자가 볼 수 있는 파일만 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/v1/resources/{resourceSeq}/similar")
@Tag(name = "AI Similar Documents")
public class ResourceSimilarController {

    private final ResourceSimilarUseCase resourceSimilarUseCase;

    @Operation(
            summary = "Find documents similar to a file",
            description =
                    "Returns files you can view whose content is similar to this file's, most similar first. Uses the search index only; no content is sent to an external AI service.")
    @GetMapping
    @CheckResourcePermission(SharePermissionType.VIEW)
    public ResponseEntity<ApiResponse<ResourceSimilarResponse>> find(
            ResourceSimilarRequest request, @AuthenticationPrincipal CustomUserDetails details) {
        return ApiResponse.success(ResourceSimilarResponse.from(
                resourceSimilarUseCase.find(request.resourceSeq(), request.ss(), details.getUserSeq())));
    }
}
