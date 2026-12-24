package com.stowbase.drive.external.s3.service;

import com.stowbase.drive.storage.condition.ConditionalOnStorageType;
import com.stowbase.drive.storage.enums.StorageType;
import com.stowbase.identity.quota.capacity.StorageCapacity;
import com.stowbase.identity.quota.capacity.StorageCapacityProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@ConditionalOnStorageType(StorageType.S3)
@Service
@RequiredArgsConstructor
public class S3AdminService implements StorageCapacityProvider {
    @Override
    public StorageCapacity getStorageCapacity() {
        return StorageCapacity.unlimited();
    }
}
