package com.thinkfree.drive.pii.share;

import com.thinkfree.drive.auditlog.context.AuditLogContext;
import com.thinkfree.drive.auditlog.context.AuditLogContextHolder;
import com.thinkfree.drive.auditlog.enums.EventName;
import com.thinkfree.drive.auditlog.lookup.share.ShareAuditLookupService;
import com.thinkfree.drive.auditlog.recorder.ImmediateAuditLogRecorder;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.objectmapper.util.ObjectMapperUtil;
import com.thinkfree.drive.pii.exception.PiiErrorCode;
import com.thinkfree.drive.pii.policy.PiiSharePolicy;
import com.thinkfree.drive.pii.policy.PiiTenantPolicy;
import com.thinkfree.drive.user.service.UserFindService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import com.thinkfree.drive.share.enums.ShareType;
import com.thinkfree.drive.user.data.UserData;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 고위험(HIGH) 민감정보 파일의 회사 밖 공유(설계 §4) — 공유를 저장하기 전에 부른다.
 * <ul>
 *   <li>테넌트가 탐지를 끄거나 정책이 OFF 면 묻지 않는다</li>
 *   <li>WARN: 확인 없이 오면 {@code PII_001}(요약을 errors 로) — 확인하고 오면 허용하고 {@code SHARE_PII_ACKNOWLEDGED}</li>
 *   <li>BLOCK: {@code PII_002} 와 {@code SHARE_PII_BLOCKED}(거절이라 트랜잭션과 무관하게 바로 남긴다)</li>
 * </ul>
 * 검사 전 파일은 막지 않는다 — 탐지는 최선 노력이고, 업무를 막는 근거는 확인된 결과뿐이다.
 * 정책은 리소스 주인의 테넌트 것을 따른다(다시 공유하는 사람의 테넌트가 아니라).
 */
@Component
@RequiredArgsConstructor
public class PiiShareGuard {

    static final String BLOCKED = "FAILURE";

    private final PiiTenantPolicy tenantPolicy;
    private final PiiExposureRepository repository;
    private final UserFindService userFindService;
    private final ShareAuditLookupService shareAuditLookupService;
    private final ImmediateAuditLogRecorder immediateRecorder;
    private final ObjectMapperUtil objectMapperUtil;

    /**
     * 공유 요청 — 저장 전에 아는 값만으로 만든다.
     *
     * @param before          지금 공유 유형 — 새 공유면 null
     * @param after           요청한 공유 유형
     * @param targets         요청한 대상 전체(검증을 거친 사용자)
     * @param existingTargets 지금 대상 — 이미 공유받은 사람은 새 노출이 아니다
     * @param acknowledged    PII_001 을 받고 사용자가 확인했다
     */
    public record Request(int ownerUserSeq, long resourceSeq, String resourceName, ShareType before, ShareType after,
                          Collection<UserData> targets, Set<Integer> existingTargets, Boolean acknowledged) {
    }

    public void check(Request request) {
        Integer tenantSeq = userFindService.findTenantSeqByUserSeq(request.ownerUserSeq());
        if (!tenantPolicy.isEnabled(tenantSeq)) {
            return;
        }
        PiiShareScope scope = PiiShareScope.of(request.before(), request.after(), request.targets(), request.existingTargets(), tenantSeq);
        if (scope == null) {
            return;
        }
        PiiSharePolicy policy = tenantPolicy.sharePolicy(tenantSeq);
        if (policy == PiiSharePolicy.OFF) {
            return;
        }
        var high = repository.findHighRisk(request.ownerUserSeq(), request.resourceSeq());
        if (high.isEmpty()) {
            return;
        }
        var finding = PiiShareFinding.of(scope, high);
        var target = new Target(request.ownerUserSeq(), request.resourceSeq(), request.resourceName(), tenantSeq);
        if (policy == PiiSharePolicy.BLOCK) {
            immediateRecorder.record(List.of(audit(EventName.SHARE_PII_BLOCKED, target, finding).outcomeStatus(BLOCKED).build()));
            throw ApiRuntimeException.type(PiiErrorCode.SHARE_BLOCKED).details(finding);
        }
        if (!Boolean.TRUE.equals(request.acknowledged())) {
            throw ApiRuntimeException.type(PiiErrorCode.SHARE_CONFIRM_REQUIRED).details(finding);
        }
        AuditLogContextHolder.add(audit(EventName.SHARE_PII_ACKNOWLEDGED, target, finding).build());   // 공유가 커밋될 때 함께 나간다
    }

    private AuditLogContext.AuditLogContextBuilder audit(EventName event, Target target, PiiShareFinding finding) {
        Map<String, Object> value = new LinkedHashMap<>();   // shareType 키는 쓰지 않는다 — 감사 전송이 공유 범위로 읽는다
        value.put("scope", finding.scope());
        value.put("highFiles", finding.highFiles());
        value.put("counts", finding.counts());
        return AuditLogContext.builder()
                              .eventName(event)
                              .objectSeq(target.resourceSeq())
                              .objectName(target.resourceName())
                              .resourcePath(shareAuditLookupService.findResourcePath(target.resourceSeq(), target.ownerUserSeq()))
                              .tenantSeq(target.tenantSeq())   // 정책을 정한 주인 테넌트의 기록
                              .afterValue(objectMapperUtil.writeValueAsString(value));
    }

    private record Target(int ownerUserSeq, long resourceSeq, String resourceName, Integer tenantSeq) {
    }
}
