package com.stowbase.content.adapter.in.web.admin.documentai.controller;

import com.stowbase.common.response.ApiResponse;
import com.stowbase.content.adapter.in.web.admin.documentai.request.DocumentAiSettingRequest;
import com.stowbase.content.adapter.in.web.admin.documentai.response.DocumentAiStatusResponse;
import com.stowbase.content.adapter.in.web.admin.documentai.usecase.AdminDocumentAiUseCase;
import com.stowbase.identity.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Admin - Document AI")
@RestController
@RequestMapping("/api/v1/admins/document-ai")
@RequiredArgsConstructor
public class AdminDocumentAiController {

    private final AdminDocumentAiUseCase adminDocumentAiUseCase;

    @Operation(
            summary = "Get document AI status",
            description =
                    "Returns whether document AI is available on this server, whether the tenant opted in, and per-status file counts.")
    @GetMapping
    public ResponseEntity<ApiResponse<DocumentAiStatusResponse>> status() {
        return ApiResponse.success(adminDocumentAiUseCase.status());
    }

    @Operation(
            summary = "Enable or disable document AI for the tenant",
            description =
                    "File contents are sent to an external AI API only when this is enabled. Disabled by default.")
    @PutMapping
    public ResponseEntity<ApiResponse<Void>> update(
            @Valid @RequestBody DocumentAiSettingRequest request, @AuthenticationPrincipal CustomUserDetails details) {
        adminDocumentAiUseCase.update(request.enabled(), details.getUserSeq());
        return ApiResponse.success();
    }

    @Operation(
            summary = "Backfill existing files",
            description =
                    "Queues every existing file of the tenant for text extraction and indexing. Runs in the background.")
    @PostMapping("/backfill")
    public ResponseEntity<ApiResponse<Void>> backfill() {
        adminDocumentAiUseCase.backfill();
        return ApiResponse.success();
    }
}
