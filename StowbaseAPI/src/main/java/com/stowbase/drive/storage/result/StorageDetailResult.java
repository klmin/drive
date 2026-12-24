package com.stowbase.drive.storage.result;

import com.stowbase.drive.storage.enums.StorageType;

public record StorageDetailResult(
        StorageType storageType,
        String accessKey,
        String secretKey,
        String bucketName,
        String region,
        String endPoint,
        Boolean status) {}
