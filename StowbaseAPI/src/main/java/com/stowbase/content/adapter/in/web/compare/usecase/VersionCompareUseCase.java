package com.stowbase.content.adapter.in.web.compare.usecase;

import com.stowbase.audit.aspect.annotation.AuditLog;
import com.stowbase.audit.enums.EventName;
import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.ratelimit.HeavyApiRateLimitGuard;
import com.stowbase.common.util.MapStructUtil;
import com.stowbase.content.docai.compare.VersionCompareService;
import com.stowbase.content.docai.compare.VersionComparison;
import com.stowbase.content.docai.compare.VersionSummary;
import com.stowbase.content.docai.compare.VersionSummaryService;
import com.stowbase.content.docai.exception.DocumentAiErrorCode;
import com.stowbase.drive.resource.audit.ResourceAuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class VersionCompareUseCase {

    private final VersionCompareService versionCompareService;
    private final ObjectProvider<VersionSummaryService> versionSummaryService;
    private final HeavyApiRateLimitGuard rateLimitGuard;
    private final ResourceAuditService resourceAuditService;

    @AuditLog
    public VersionComparison compare(
            long resourceSeq, Integer sharedByUserSeq, long fromSeq, Long toSeq, int requestUserSeq) {
        rateLimitGuard.checkVersionCompare(requestUserSeq);
        int userSeq = MapStructUtil.resolveUserSeq(sharedByUserSeq, requestUserSeq);
        var comparison = versionCompareService.compare(userSeq, resourceSeq, fromSeq, toSeq, requestUserSeq);
        // 본문이 실제로 드러나는 경우만 미리보기와 같게 남긴다
        if (!comparison.changes().isEmpty()) {
            resourceAuditService.record(EventName.FILE_PREVIEW, resourceSeq, userSeq);
        }
        return comparison;
    }

    /** 바뀐 점 요약 — 서버에 LLM 이 설정되지 않았으면(빈 없음) 503 */
    @AuditLog
    public VersionSummary summarize(
            long resourceSeq, Integer sharedByUserSeq, long fromSeq, Long toSeq, int requestUserSeq) {
        var service = versionSummaryService.getIfAvailable();
        if (service == null) {
            throw ApiRuntimeException.type(DocumentAiErrorCode.DISABLED);
        }
        rateLimitGuard.checkVersionCompare(requestUserSeq);
        int userSeq = MapStructUtil.resolveUserSeq(sharedByUserSeq, requestUserSeq);
        var summary = service.summarize(userSeq, resourceSeq, fromSeq, toSeq, requestUserSeq);
        if (summary.summary() != null) {
            resourceAuditService.record(EventName.FILE_PREVIEW, resourceSeq, userSeq);
        }
        return summary;
    }
}
