package com.stowbase.storage.result;

import com.stowbase.storage.enums.StorageType;

public record StorageDetailResult(
        StorageType storageType,
        String accessKey,
        String secretKey,
        String bucketName,
        String region,
        String endPoint,
        Boolean status) {}
