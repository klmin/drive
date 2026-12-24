package com.stowbase.content.adapter.in.web.admin.pii.controller;

import com.stowbase.common.page.CursorApiPage;
import com.stowbase.common.page.request.CursorPagingRequest;
import com.stowbase.common.response.ApiResponse;
import com.stowbase.content.adapter.in.web.admin.pii.request.PiiSettingRequest;
import com.stowbase.content.adapter.in.web.admin.pii.response.PiiHighFileResponse;
import com.stowbase.content.adapter.in.web.admin.pii.response.PiiStatusResponse;
import com.stowbase.content.adapter.in.web.admin.pii.usecase.AdminPiiUseCase;
import com.stowbase.identity.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Admin - Personal data detection")
@RestController
@RequestMapping("/api/v1/admins/pii")
@RequiredArgsConstructor
public class AdminPiiController {

    private final AdminPiiUseCase adminPiiUseCase;

    @Operation(
            summary = "Get personal data detection status",
            description =
                    "Returns whether detection is available on this server, the tenant's settings and file counts by level.")
    @GetMapping
    public ResponseEntity<ApiResponse<PiiStatusResponse>> status() {
        return ApiResponse.success(adminPiiUseCase.status());
    }

    @Operation(
            summary = "Change personal data detection settings",
            description =
                    "Turns detection on or off and chooses what happens when files with high-risk personal data are shared outside the organization.")
    @PutMapping
    public ResponseEntity<ApiResponse<Void>> update(
            @Valid @RequestBody PiiSettingRequest request, @AuthenticationPrincipal CustomUserDetails details) {
        adminPiiUseCase.update(request.scanEnabled(), request.sharePolicy(), details.getUserSeq());
        return ApiResponse.success();
    }

    @Operation(
            summary = "List files with high-risk personal data",
            description =
                    "Files outside the trash whose current content holds high-risk personal data, most recently scanned first.")
    @GetMapping("/high-files")
    public ResponseEntity<ApiResponse<List<PiiHighFileResponse>>> highFiles(
            @ModelAttribute @Valid CursorPagingRequest paging) {
        var page = adminPiiUseCase.highFiles(paging.cv(), paging.ci(), paging.ps());
        var files = page.list().stream()
                .map(f -> new PiiHighFileResponse(
                        f.userSeq(),
                        f.userId(),
                        f.userName(),
                        f.resourceSeq(),
                        f.fileName(),
                        f.folderPath(),
                        f.counts(),
                        f.firstPage(),
                        f.truncated(),
                        f.scannedAt()))
                .toList();
        return ApiResponse.successWithCursor(
                files,
                CursorApiPage.of(page.pageSize(), page.nextCursorValue(), page.nextCursor(), null, page.hasNext()));
    }

    @Operation(
            summary = "Scan existing files",
            description =
                    "Queues every file of the tenant that has no result yet. Runs in the background and is safe to repeat.")
    @PostMapping("/backfill")
    public ResponseEntity<ApiResponse<Void>> backfill() {
        adminPiiUseCase.backfill();
        return ApiResponse.success();
    }
}
