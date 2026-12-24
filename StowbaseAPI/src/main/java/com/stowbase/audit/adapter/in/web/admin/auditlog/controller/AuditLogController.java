package com.stowbase.audit.adapter.in.web.admin.auditlog.controller;

import com.stowbase.audit.adapter.in.web.admin.auditlog.request.AuditLogSearchRequest;
import com.stowbase.audit.adapter.in.web.admin.auditlog.response.AuditLogCsvExport;
import com.stowbase.audit.adapter.in.web.admin.auditlog.response.AuditLogItemResponse;
import com.stowbase.audit.adapter.in.web.admin.auditlog.usecase.AuditLogQueryUseCase;
import com.stowbase.common.config.externalapi.ExternalApi;
import com.stowbase.common.page.request.PagingRequest;
import com.stowbase.common.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 감사 로그 조회 — 관리자용. 어디에 저장하는지(Governance·DB)는 {@link AuditLogQueryUseCase} 구현이 정한다 */
@Tag(name = "Admin - Audit logs")
@RestController
@RequestMapping("/api/v1/admins/audit-logs")
@RequiredArgsConstructor
public class AuditLogController {

    private final AuditLogQueryUseCase auditLogQueryUseCase;

    @ExternalApi
    @Operation(
            summary = "List tenant audit events",
            description =
                    "Returns a page of audit events matching the requested user, date, category, action, and channel filters.")
    @GetMapping
    public ResponseEntity<ApiResponse<List<AuditLogItemResponse>>> list(
            @ModelAttribute AuditLogSearchRequest request, @ModelAttribute @Valid PagingRequest pagingRequest) {
        var response = auditLogQueryUseCase.search(request, pagingRequest);
        return ApiResponse.success(response.getList(), response.getPage());
    }

    /**
     * 파일 전체를 힙에 들지 않도록 조각을 받는 즉시 흘려보낸다 — 크기를 미리 모르므로 Content-Length는 없다.
     * StreamingResponseBody(서블릿 비동기) 대신 요청 스레드에서 직접 쓴다 — 다운로드 스트림 풀(StreamingAsyncConfig)과
     * {@code spring.mvc.async.request-timeout} 설정에 묶이지 않게 한다. 동시 실행은 유스케이스가 따로 제한한다.
     */
    @ExternalApi
    @Operation(
            summary = "Export tenant audit events",
            description =
                    "Downloads matching audit events as CSV. The export covers at most 92 days and defaults to the most recent 92 days.")
    @GetMapping("/export")
    public void export(@ModelAttribute AuditLogSearchRequest request, HttpServletResponse response) throws IOException {
        AuditLogCsvExport export = auditLogQueryUseCase.export(request);
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(export.fileName(), StandardCharsets.UTF_8)
                .build();
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, disposition.toString());
        response.setContentType("text/csv");
        export.body().writeTo(response.getOutputStream());
    }
}
