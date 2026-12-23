package com.thinkfree.drive.api.v1.admin.documentai.usecase;

import com.thinkfree.drive.api.v1.admin.documentai.response.DocumentAiStatusResponse;
import com.thinkfree.drive.docai.backfill.DocumentBackfillService;
import com.thinkfree.drive.docai.config.DocumentAiProperty;
import com.thinkfree.drive.docai.exception.DocumentAiErrorCode;
import com.thinkfree.drive.docai.repository.DocumentRepository;
import com.thinkfree.drive.docai.tenant.DocumentAiTenantPolicy;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.global.security.TenantContext;
import com.thinkfree.drive.systemconfig.service.SystemConfigFindService;
import com.thinkfree.drive.systemconfig.service.SystemConfigService;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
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
    private final ObjectProvider<DocumentBackfillService> backfillService;

    public DocumentAiStatusResponse status() {
        Integer tenantSeq = TenantContext.getOrThrow();
        boolean enabled = systemConfigFindService.isDocumentAiEnabled(tenantSeq);
        return new DocumentAiStatusResponse(
                property.enabled(),
                enabled,
                property.enabled() ? documentRepository.countByStatusOfTenant(tenantSeq) : Map.of());
    }

    public void update(boolean enabled, int requestUserSeq) {
        Integer tenantSeq = TenantContext.getOrThrow();
        systemConfigService.upsertDocumentAiStatus(tenantSeq, enabled, requestUserSeq);
        tenantPolicy.evict(tenantSeq);
    }

    /** 기존 파일 일괄 투입(비동기) — 켜져 있어야 한다 */
    public void backfill() {
        Integer tenantSeq = TenantContext.getOrThrow();
        var service = backfillService.getIfAvailable();
        if (service == null) {
            throw ApiRuntimeException.type(DocumentAiErrorCode.DISABLED);
        }
        if (!systemConfigFindService.isDocumentAiEnabled(tenantSeq)) {
            throw ApiRuntimeException.type(DocumentAiErrorCode.TENANT_DISABLED);
        }
        service.enqueueTenantAsync(tenantSeq);
    }
}
