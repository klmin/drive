package com.thinkfree.drive.quota.service;

import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.notification.dto.NotificationQuotaExceededDto;
import com.thinkfree.drive.notification.service.NotificationRetryService;
import com.thinkfree.drive.quota.exception.QuotaErrorCode;
import com.thinkfree.drive.quota.exception.QuotaException;
import com.thinkfree.drive.storage.result.StorageCapacityResult;
import com.thinkfree.drive.storage.service.StorageAdminService;
import com.thinkfree.drive.user.entity.User;
import com.thinkfree.drive.user.service.UserService;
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
    private final StorageAdminService storageAdminService;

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

    public boolean canIncrease(long requestedQuotaBytes) {

        if (requestedQuotaBytes < 0) {
            throw new IllegalArgumentException("additionalBytes must be >= 0");
        }

        if (requestedQuotaBytes == 0) {
            return true;
        }

        StorageCapacityResult storageCapacityResult = storageAdminService.getStorageCapacity();

        return switch (storageCapacityResult.capacityMode()) {
            case UNLIMITED -> true;
            case LIMITED -> storageCapacityResult.totalAvailBytes() >= requestedQuotaBytes;
        };
    }

    /** 할당량(무제한 없음, 역할별 값은 호출부가 TenantQuotaPolicy.resolveUserQuota 로 확정)만큼 스토리지 가용량이 있는지 */
    public void ensureCanAssignQuotaIncrease(long requestedQuotaBytes) {
        if (!canIncrease(requestedQuotaBytes)) {
            throw new ApiRuntimeException(QuotaErrorCode.STORAGE_CAPACITY_INSUFFICIENT);
        }
    }

    public void ensureCanUpdateQuota(long newQuota, long currentQuota, long useQuotaByte) {
        if (newQuota <= currentQuota) {
            return;
        }

        long requiredQuota = newQuota - useQuotaByte;
        if (!canIncrease(requiredQuota)) {
            throw new ApiRuntimeException(QuotaErrorCode.STORAGE_CAPACITY_INSUFFICIENT);
        }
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
