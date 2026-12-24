package com.stowbase.platform.adapter.in.web.admin.systemconfig.response;

import com.stowbase.drive.storage.enums.StorageType;

public record StorageResponse(
        StorageType storageType,
        String accessKey,
        String secretKey,
        String bucketName,
        String region,
        String endPoint,
        Boolean status) {}
