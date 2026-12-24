package com.stowbase.drive.external.ceph.dashboard.service;

import com.stowbase.drive.external.ceph.dashboard.client.CephDashboardClient;
import com.stowbase.drive.storage.condition.ConditionalOnStorageType;
import com.stowbase.drive.storage.enums.StorageType;
import com.stowbase.identity.quota.capacity.CapacityMode;
import com.stowbase.identity.quota.capacity.StorageCapacity;
import com.stowbase.identity.quota.capacity.StorageCapacityProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@ConditionalOnStorageType(StorageType.CEPH)
@Service
@RequiredArgsConstructor
@Slf4j
public class CephAdminService implements StorageCapacityProvider {

    private final CephDashboardClient cephDashboardClient;

    @Override
    public StorageCapacity getStorageCapacity() {
        var response = cephDashboardClient.capacity();
        return new StorageCapacity(
                CapacityMode.LIMITED, response.totalAvailBytes(), response.totalBytes(), response.totalUsedRawBytes());
    }
}
