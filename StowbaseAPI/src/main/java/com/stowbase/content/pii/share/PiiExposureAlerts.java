package com.stowbase.content.pii.share;

import com.stowbase.common.constants.StowbaseConstants;
import com.stowbase.content.pii.policy.PiiSharePolicy;
import com.stowbase.content.pii.policy.PiiTenantPolicy;
import com.stowbase.notification.dto.NotificationWithEventSaveDto;
import com.stowbase.notification.event.enums.ActionType;
import com.stowbase.notification.service.NotificationService;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 이미 회사 밖으로 열린 공유(전체 공개 링크·다른 테넌트 사용자) 아래 파일이 새로 고위험(HIGH)이 되면 파일 주인에게 알린다
 * (설계 §4-4). 공유할 때의 경고·차단({@link PiiShareGuard})이 놓치는 경우 — 공유된 폴더에 나중에 올라온 파일, 내용이 바뀐 파일.
 * <p>검사 결과 저장 뒤의 부수 효과라 실패를 삼킨다(최선 노력). 공유 정책이 OFF인 테넌트에는 알리지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PiiExposureAlerts {

    private final PiiExposureRepository exposureRepository;
    private final PiiTenantPolicy tenantPolicy;
    private final NotificationService notificationService;

    public void highFound(int tenantSeq, int ownerUserSeq, long resourceSeq, String fileName) {
        try {
            if (tenantPolicy.sharePolicy(tenantSeq) == PiiSharePolicy.OFF
                    || exposureRepository
                            .findExposure(ownerUserSeq, resourceSeq, tenantSeq)
                            .isEmpty()) {
                return;
            }
            notificationService.saveNotificationWithEvent(NotificationWithEventSaveDto.builder()
                    .actionType(ActionType.PII_EXPOSED)
                    .resourceSeq(resourceSeq)
                    .fileName(fileName)
                    .targetUserSeqList(List.of(ownerUserSeq))
                    .actorUserSeq(StowbaseConstants.SUPER_ADMIN_USER_SEQ)
                    .occurredDatetime(Instant.now())
                    .tenantSeq(tenantSeq)
                    .build());
        } catch (RuntimeException e) {
            log.error(
                    "[PiiAlert] exposure alert failed - swallowed. userSeq={} resourceSeq={}",
                    ownerUserSeq,
                    resourceSeq,
                    e);
        }
    }
}
