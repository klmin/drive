package com.stowbase.content.adapter.in.web.admin.documentai.usecase;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.security.TenantContext;
import com.stowbase.content.adapter.in.web.admin.documentai.response.DocumentAiStatusResponse;
import com.stowbase.content.docai.backfill.DocumentBackfillService;
import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.exception.DocumentAiErrorCode;
import com.stowbase.content.docai.repository.DocumentRepository;
import com.stowbase.content.docai.tenant.DocumentAiTenantPolicy;
import com.stowbase.platform.systemconfig.service.SystemConfigFindService;
import com.stowbase.platform.systemconfig.service.SystemConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 테넌트 관리자 — 문서 AI opt-in·상태·백필. 모두 요청자 테넌트(TenantContext) 범위 */
@Service
@RequiredArgsConstructor
public class AdminDocumentAiUseCase {

    private final DocumentAiProperty property;
    private final SystemConfigFindService systemConfigFindService;
    private final SystemConfigService systemConfigService;
    private final DocumentAiTenantPolicy tenantPolicy;
    private final DocumentRepository documentRepository;
    private final DocumentBackfillService backfillService;

    public DocumentAiStatusResponse status() {
        Integer tenantSeq = TenantContext.getOrThrow();
        boolean enabled = systemConfigFindService.isDocumentAiEnabled(tenantSeq);
        return new DocumentAiStatusResponse(
                property.embedding().isConfigured(), enabled, documentRepository.countByStatusOfTenant(tenantSeq));
    }

    public void update(boolean enabled, int requestUserSeq) {
        Integer tenantSeq = TenantContext.getOrThrow();
        systemConfigService.upsertDocumentAiStatus(tenantSeq, enabled, requestUserSeq);
        tenantPolicy.evict(tenantSeq);
    }

    /** 기존 파일 일괄 투입(비동기) — 켜져 있어야 한다 */
    public void backfill() {
        Integer tenantSeq = TenantContext.getOrThrow();
        if (!systemConfigFindService.isDocumentAiEnabled(tenantSeq)) {
            throw ApiRuntimeException.type(DocumentAiErrorCode.TENANT_DISABLED);
        }
        backfillService.enqueueTenantAsync(tenantSeq);
    }
}
