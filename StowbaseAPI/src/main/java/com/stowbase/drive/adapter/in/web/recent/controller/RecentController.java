package com.stowbase.drive.adapter.in.web.recent.controller;

import com.stowbase.common.config.externalapi.ExternalApi;
import com.stowbase.common.page.request.CursorPagingRequest;
import com.stowbase.common.response.ApiResponse;
import com.stowbase.drive.adapter.in.web.recent.converter.RecentRequestConverter;
import com.stowbase.drive.adapter.in.web.recent.converter.RecentResponseConverter;
import com.stowbase.drive.adapter.in.web.recent.request.RecentListRequest;
import com.stowbase.drive.adapter.in.web.recent.request.RecentSaveRequest;
import com.stowbase.drive.adapter.in.web.recent.response.RecentListResponse;
import com.stowbase.drive.application.recent.RecentUseCase;
import com.stowbase.drive.permission.aspect.annotation.CheckResourcePermission;
import com.stowbase.drive.permission.enums.SharePermissionType;
import com.stowbase.identity.apikey.enums.ApiKeyScope;
import com.stowbase.identity.security.CustomUserDetails;
import com.stowbase.identity.security.RequiredApiScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/recent")
@RequiredArgsConstructor
@Tag(name = "Recent")
public class RecentController {

    private final RecentUseCase recentUseCase;
    private final RecentRequestConverter requestConverter;
    private final RecentResponseConverter responseConverter;

    @ExternalApi
    @Operation(summary = "List recent items", description = "Returns a page of the signed-in user's recent items.")
    @GetMapping
    public ResponseEntity<ApiResponse<List<RecentListResponse>>> findAllPaginated(
            @ModelAttribute @Valid RecentListRequest request,
            @ModelAttribute @Valid CursorPagingRequest pagingRequest,
            @AuthenticationPrincipal CustomUserDetails details) {
        var command = requestConverter.toListCommand(request, pagingRequest);
        var pageInfo = recentUseCase.findAllPaginated(command, details.getUserSeq());
        return ApiResponse.successWithCursor(
                responseConverter.toListResponse(pageInfo.list()), responseConverter.toCursorApiPage(pageInfo));
    }

    @ExternalApi
    @Operation(
            summary = "Record a recent item",
            description = "Records the supplied resource in the signed-in user's recent items.")
    @RequiredApiScope(ApiKeyScope.WRITE)
    @CheckResourcePermission(SharePermissionType.VIEW)
    @PostMapping
    public ResponseEntity<ApiResponse<Void>> save(
            @RequestBody @Valid RecentSaveRequest request, @AuthenticationPrincipal CustomUserDetails details) {
        recentUseCase.save(requestConverter.toSaveCommand(request), details.getUserSeq());
        return ApiResponse.success();
    }
}
