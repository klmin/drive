package com.stowbase.identity.quota.capacity;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.identity.quota.exception.QuotaErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 할당량을 늘릴 만큼 스토리지에 여유가 있는지 */
@Component
@RequiredArgsConstructor
public class StorageCapacityGuard {

    private final StorageCapacityProvider storageCapacityProvider;

    public boolean canIncrease(long requestedQuotaBytes) {

        if (requestedQuotaBytes < 0) {
            throw new IllegalArgumentException("additionalBytes must be >= 0");
        }

        if (requestedQuotaBytes == 0) {
            return true;
        }

        StorageCapacity capacity = storageCapacityProvider.getStorageCapacity();

        return switch (capacity.capacityMode()) {
            case UNLIMITED -> true;
            case LIMITED -> capacity.totalAvailBytes() >= requestedQuotaBytes;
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
}
