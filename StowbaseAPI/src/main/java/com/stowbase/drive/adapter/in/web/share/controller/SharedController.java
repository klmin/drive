package com.stowbase.drive.adapter.in.web.share.controller;

import com.stowbase.common.config.externalapi.ExternalApi;
import com.stowbase.common.page.request.CursorPagingRequest;
import com.stowbase.common.response.ApiResponse;
import com.stowbase.drive.adapter.in.web.share.converter.SharedRequestConverter;
import com.stowbase.drive.adapter.in.web.share.converter.SharedResponseConverter;
import com.stowbase.drive.adapter.in.web.share.request.SharedListRequest;
import com.stowbase.drive.adapter.in.web.share.response.SharedListResponse;
import com.stowbase.drive.application.share.ShareTargetUseCase;
import com.stowbase.identity.security.CustomUserDetails;
import com.stowbase.identity.tenant.policy.TenantFeature;
import com.stowbase.identity.tenant.policy.TenantRestriction;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/shared")
@RequiredArgsConstructor
@Tag(name = "Sharing")
public class SharedController {

    private final ShareTargetUseCase shareTargetUseCase;
    private final SharedRequestConverter sharedRequestConverter;
    private final SharedResponseConverter sharedResponseConverter;

    @ExternalApi
    @Operation(
            summary = "List shared items",
            description = "Returns a page of shared resources matching the supplied filters for the signed-in user.")
    @GetMapping
    @TenantRestriction(TenantFeature.SHARE)
    public ResponseEntity<ApiResponse<List<SharedListResponse>>> findAllPaginated(
            @ModelAttribute @Valid SharedListRequest request,
            @ModelAttribute @Valid CursorPagingRequest pagingRequest,
            @AuthenticationPrincipal CustomUserDetails details) {
        var command = sharedRequestConverter.toListCommand(request, pagingRequest);
        var pageInfo = shareTargetUseCase.findAllPaginated(command, details.getUserSeq());
        return ApiResponse.successWithCursor(
                sharedResponseConverter.toListResponse(pageInfo.list()),
                sharedResponseConverter.toCursorApiPage(pageInfo));
    }
}
