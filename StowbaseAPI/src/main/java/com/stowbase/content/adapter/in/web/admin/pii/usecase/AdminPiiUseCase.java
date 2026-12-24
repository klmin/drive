package com.stowbase.content.adapter.in.web.admin.pii.usecase;

import com.stowbase.audit.aspect.annotation.AuditLog;
import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.page.info.CursorPageInfo;
import com.stowbase.common.security.TenantContext;
import com.stowbase.content.adapter.in.web.admin.pii.response.PiiStatusResponse;
import com.stowbase.content.pii.backfill.PiiBackfillService;
import com.stowbase.content.pii.config.PiiProperty;
import com.stowbase.content.pii.exception.PiiErrorCode;
import com.stowbase.content.pii.policy.PiiSharePolicy;
import com.stowbase.content.pii.policy.PiiTenantPolicy;
import com.stowbase.content.pii.query.PiiQueryRepository;
import com.stowbase.content.pii.query.PiiQueryRepository.Cursor;
import com.stowbase.content.pii.query.PiiQueryRepository.HighFile;
import com.stowbase.identity.setting.audit.SettingAuditService;
import com.stowbase.platform.systemconfig.service.SystemConfigFindService;
import com.stowbase.platform.systemconfig.service.SystemConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 테넌트 관리자 — 민감정보 탐지 설정·현황·고위험 파일·백필(설계 Phase 3). 모두 요청자 테넌트(TenantContext) 범위 */
@Service
@RequiredArgsConstructor
public class AdminPiiUseCase {

    static final String SCAN_SETTING = "piiScan";
    static final String SHARE_POLICY_SETTING = "piiSharePolicy";

    private final PiiProperty property;
    private final SystemConfigFindService settings;
    private final SystemConfigService systemConfigService;
    private final SettingAuditService settingAuditService;
    private final PiiTenantPolicy tenantPolicy;
    private final PiiQueryRepository queryRepository;
    private final PiiBackfillService backfillService;

    @Transactional(readOnly = true)
    public PiiStatusResponse status() {
        int tenantSeq = TenantContext.getOrThrow();
        return new PiiStatusResponse(
                settings.isPiiScanEnabled(tenantSeq),
                PiiSharePolicy.parse(settings.findPiiSharePolicy(tenantSeq)),
                property.lowThreshold(),
                queryRepository.countByLevelOfTenant(tenantSeq));
    }

    /** 바꾼 서버는 캐시를 바로 비운다 — 다른 서버는 최대 30초 늦게 반영된다 */
    @Transactional
    @AuditLog
    public void update(boolean scanEnabled, PiiSharePolicy sharePolicy, int requestUserSeq) {
        int tenantSeq = TenantContext.getOrThrow();
        boolean scanBefore = settings.isPiiScanEnabled(tenantSeq);
        PiiSharePolicy policyBefore = PiiSharePolicy.parse(settings.findPiiSharePolicy(tenantSeq));
        systemConfigService.upsertPiiScanStatus(tenantSeq, scanEnabled, requestUserSeq);
        systemConfigService.upsertPiiSharePolicy(tenantSeq, sharePolicy.name(), requestUserSeq);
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

    /** 기존 파일 검사(비동기) — 테넌트 설정이 켜져 있어야 한다 */
    public void backfill() {
        int tenantSeq = TenantContext.getOrThrow();
        if (!settings.isPiiScanEnabled(tenantSeq)) {
            throw ApiRuntimeException.type(PiiErrorCode.TENANT_DISABLED);
        }
        backfillService.enqueueTenantAsync(tenantSeq);
    }
}
