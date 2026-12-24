package com.stowbase.identity.quota.capacity;

import com.stowbase.common.constants.StowbaseConstants;

public record StorageCapacity(CapacityMode capacityMode, long totalAvailBytes, long totalBytes, long totalUsedBytes) {
    public static StorageCapacity unlimited() {
        return new StorageCapacity(
                CapacityMode.UNLIMITED,
                StowbaseConstants.UNLIMITED_QUOTA,
                StowbaseConstants.UNLIMITED_QUOTA,
                StowbaseConstants.UNLIMITED_QUOTA);
    }
}
