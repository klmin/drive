package com.stowbase.drive.quota.service;

import com.stowbase.drive.metrics.user.service.UserMetricsService;
import com.stowbase.drive.upload.session.service.UploadSessionTxService;
import com.stowbase.identity.quota.usage.UserStorageUsage;
import com.stowbase.identity.quota.usage.UserStorageUsageFinder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class DriveStorageUsageFinder implements UserStorageUsageFinder {

    private final UserMetricsService userMetricsService;
    private final UploadSessionTxService uploadSessionTxService;

    @Override
    public UserStorageUsage findUsage(int userSeq) {
        return userMetricsService.getStorageUsageMetrics(userSeq);
    }

    @Override
    public long sumUploadingByte(int userSeq) {
        return uploadSessionTxService.sumUploadingByte(userSeq);
    }
}
