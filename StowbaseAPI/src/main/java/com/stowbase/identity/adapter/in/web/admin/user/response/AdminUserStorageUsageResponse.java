package com.stowbase.identity.adapter.in.web.admin.user.response;

public record AdminUserStorageUsageResponse(
        Long totalQuotaBytes, Long totalUsedBytes, Long liveUsedBytes, Long versionUsedBytes, Long trashUsedBytes) {}
