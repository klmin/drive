package com.stowbase.identity.quota.usage;

public record UserStorageUsage(
        Long totalQuotaBytes, Long totalUsedBytes, Long liveUsedBytes, Long versionUsedBytes, Long trashUsedBytes) {}
