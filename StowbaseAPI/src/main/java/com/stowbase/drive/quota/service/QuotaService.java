package com.stowbase.drive.quota.service;

import com.stowbase.drive.quota.exception.QuotaException;
import com.stowbase.identity.quota.exception.QuotaErrorCode;
import com.stowbase.identity.user.entity.User;
import com.stowbase.identity.user.service.UserService;
import com.stowbase.notification.dto.NotificationQuotaExceededDto;
import com.stowbase.notification.service.NotificationRetryService;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class QuotaService {

    private final UserService userService;
    private final NotificationRetryService notificationRetryService;

    @Transactional
    public void moveQuota(Long additionalBytes, int userSeq, int targetUserSeq, int actorUserSeq) {

        User user = userService.lockUserBySeq(targetUserSeq);

        if (user.wouldExceedQuota(additionalBytes)) {
            quotaExceededNotify(targetUserSeq, actorUserSeq);
            throw new QuotaException(QuotaErrorCode.IS_FULL);
        }

        userService.increaseUseQuotaByte(additionalBytes, targetUserSeq);
        userService.decreaseUseQuotaByte(additionalBytes, userSeq);

        updateQuotaByteLog("increaseUseQuotaByte", targetUserSeq, additionalBytes);
        updateQuotaByteLog("decreaseUseQuotaByte", userSeq, additionalBytes);
    }

    private void updateQuotaByteLog(String message, int userSeq, Long additionalBytes) {
        log.info("[{}] userSeq : {}, additionalBytes : {}", message, userSeq, additionalBytes);
    }

    /** 용량 초과 알림 — 업로드 세션(시작 사전 검사·커밋 최종 판정)이 IS_FULL 로 끝났을 때 트랜잭션 밖에서 부른다. */
    public void notifyQuotaExceeded(int userSeq, int actorUserSeq) {
        quotaExceededNotify(userSeq, actorUserSeq);
    }

    private void quotaExceededNotify(int userSeq, int actorUserSeq) {
        var now = Instant.now();
        var notificationQuotaExceededDto = new NotificationQuotaExceededDto(userSeq, actorUserSeq, now);
        notificationRetryService.quotaExceededNotify(notificationQuotaExceededDto);
    }
}
