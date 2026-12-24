package com.stowbase.content.adapter.in.web.compare.usecase;

import com.stowbase.audit.aspect.annotation.AuditLog;
import com.stowbase.audit.enums.EventName;
import com.stowbase.common.ratelimit.HeavyApiRateLimitGuard;
import com.stowbase.common.util.MapStructUtil;
import com.stowbase.content.docai.compare.VersionCompareService;
import com.stowbase.content.docai.compare.VersionComparison;
import com.stowbase.drive.resource.audit.ResourceAuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class VersionCompareUseCase {

    private final VersionCompareService versionCompareService;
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
}
