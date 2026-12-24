package com.stowbase.drive.storage.result;

import com.stowbase.common.constants.StowbaseConstants;
import com.stowbase.drive.storage.enums.CapacityMode;

public record StorageCapacityResult(
        CapacityMode capacityMode, long totalAvailBytes, long totalBytes, long totalUsedBytes) {
    public static StorageCapacityResult unlimited() {
        return new StorageCapacityResult(
                CapacityMode.UNLIMITED,
                StowbaseConstants.UNLIMITED_QUOTA,
                StowbaseConstants.UNLIMITED_QUOTA,
                StowbaseConstants.UNLIMITED_QUOTA);
    }
}
