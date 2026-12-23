package com.stowbase.external.s3.service;

import com.stowbase.storage.result.StorageCapacityResult;
import com.stowbase.storage.service.StorageAdminService;
import lombok.RequiredArgsConstructor;
import com.stowbase.storage.condition.ConditionalOnStorageType;
import com.stowbase.storage.enums.StorageType;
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
