package com.thinkfree.drive.api.v1.admin.pii.usecase;

import com.thinkfree.drive.api.v1.admin.pii.response.PiiStatusResponse;
import com.thinkfree.drive.application.page.CursorPageInfo;
import com.thinkfree.drive.auditlog.aspect.annotation.AuditLog;
import com.thinkfree.drive.auditlog.service.SettingAuditService;
import com.thinkfree.drive.docai.config.DocumentAiProperty;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.global.security.TenantContext;
import com.thinkfree.drive.pii.backfill.PiiBackfillService;
import com.thinkfree.drive.pii.config.PiiProperty;
import com.thinkfree.drive.pii.exception.PiiErrorCode;
import com.thinkfree.drive.pii.policy.PiiSharePolicy;
import com.thinkfree.drive.pii.policy.PiiTenantPolicy;
import com.thinkfree.drive.pii.query.PiiQueryRepository;
import com.thinkfree.drive.pii.query.PiiQueryRepository.Cursor;
import com.thinkfree.drive.pii.query.PiiQueryRepository.HighFile;
import com.thinkfree.drive.systemconfig.service.SystemConfigFindService;
import com.thinkfree.drive.systemconfig.service.SystemConfigService;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 테넌트 관리자 — 민감정보 탐지 설정·현황·고위험 파일·백필(설계 Phase 3). 모두 요청자 테넌트(TenantContext) 범위 */
@Service
@RequiredArgsConstructor
public class AdminPiiUseCase {

    static final String SCAN_SETTING = "piiScan";
    static final String SHARE_POLICY_SETTING = "piiSharePolicy";

    private final DocumentAiProperty documentAiProperty;
    private final PiiProperty property;
    private final SystemConfigFindService settings;
    private final SystemConfigService systemConfigService;
    private final SettingAuditService settingAuditService;
    private final PiiTenantPolicy tenantPolicy;
    private final PiiQueryRepository queryRepository;
    private final ObjectProvider<PiiBackfillService> backfillService;

    @Transactional(readOnly = true)
    public PiiStatusResponse status() {
        int tenantSeq = TenantContext.getOrThrow();
        boolean available = documentAiProperty.enabled();
        return new PiiStatusResponse(
                available,
                settings.isPiiScanEnabled(tenantSeq),
                settings.findPiiSharePolicy(tenantSeq),
                property.lowThreshold(),
                available ? queryRepository.countByLevelOfTenant(tenantSeq) : Map.of());
    }

    /** 바꾼 서버는 캐시를 바로 비운다 — 다른 서버는 최대 30초 늦게 반영된다 */
    @Transactional
    @AuditLog
    public void update(boolean scanEnabled, PiiSharePolicy sharePolicy, int requestUserSeq) {
        int tenantSeq = TenantContext.getOrThrow();
        boolean scanBefore = settings.isPiiScanEnabled(tenantSeq);
        PiiSharePolicy policyBefore = settings.findPiiSharePolicy(tenantSeq);
        systemConfigService.upsertPiiScanStatus(tenantSeq, scanEnabled, requestUserSeq);
        systemConfigService.upsertPiiSharePolicy(tenantSeq, sharePolicy, requestUserSeq);
        tenantPolicy.evict(tenantSeq);
        settingAuditService.recordSwitchChangeIfNeeded(SCAN_SETTING, scanBefore, scanEnabled);
        settingAuditService.recordChoiceChangeIfNeeded(SHARE_POLICY_SETTING, policyBefore, sharePolicy);
    }

    /** 지금 내용이 고위험인 휴지통 밖 파일 — 최근 검사 순, 커서는 (검사 시각, 파일) */
    @Transactional(readOnly = true)
    public CursorPageInfo<HighFile> highFiles(Object cursorValue, Long cursorId, int pageSize) {
        int tenantSeq = TenantContext.getOrThrow();
        Cursor after = cursorValue == null || cursorId == null ? null : new Cursor(cursorValue, cursorId);
        var files = queryRepository.findHighOfTenant(tenantSeq, after, pageSize);
        return CursorPageInfo.of(files, files, pageSize, HighFile::scannedAt, HighFile::resourceSeq, null);
    }

    /** 기존 파일 검사(비동기) — 서버와 테넌트 모두 켜져 있어야 한다 */
    public void backfill() {
        int tenantSeq = TenantContext.getOrThrow();
        var service = backfillService.getIfAvailable();
        if (service == null) {
            throw ApiRuntimeException.type(PiiErrorCode.SERVER_DISABLED);
        }
        if (!settings.isPiiScanEnabled(tenantSeq)) {
            throw ApiRuntimeException.type(PiiErrorCode.TENANT_DISABLED);
        }
        service.enqueueTenantAsync(tenantSeq);
    }
}
