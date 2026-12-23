package com.thinkfree.drive.api.v1.admin.auditlog.usecase;

import com.thinkfree.drive.api.page.request.PagingRequest;
import com.thinkfree.drive.api.page.response.PaginationResponse;
import com.thinkfree.drive.api.v1.admin.auditlog.request.AuditLogSearchRequest;
import com.thinkfree.drive.api.v1.admin.auditlog.response.AuditLogCsvExport;
import com.thinkfree.drive.api.v1.admin.auditlog.response.AuditLogItemResponse;

/** 감사 로그 조회 — 저장하는 곳(Governance 또는 DB)마다 구현이 하나씩 있다. 언제나 요청한 관리자의 테넌트만 본다 */
public interface AuditLogQueryUseCase {

    PaginationResponse<AuditLogItemResponse> search(AuditLogSearchRequest request, PagingRequest pagingRequest);

    /** 최신순 CSV. 기간은 {@link AuditLogExportRange} 의 상한을 따른다 */
    AuditLogCsvExport export(AuditLogSearchRequest request);
}
