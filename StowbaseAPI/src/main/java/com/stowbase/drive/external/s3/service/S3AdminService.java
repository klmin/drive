package com.stowbase.drive.external.s3.service;

import com.stowbase.drive.storage.condition.ConditionalOnStorageType;
import com.stowbase.drive.storage.enums.StorageType;
import com.stowbase.drive.storage.result.StorageCapacityResult;
import com.stowbase.drive.storage.service.StorageAdminService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@ConditionalOnStorageType(StorageType.S3)
@Service
@RequiredArgsConstructor
public class S3AdminService implements StorageAdminService {
    @Override
    public StorageCapacityResult getStorageCapacity() {
        return StorageCapacityResult.unlimited();
    }
}
