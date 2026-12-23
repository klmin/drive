package com.stowbase.api.v1.resource.version.response;

import com.stowbase.global.annotation.StowbaseDateTimeFormat;
import com.stowbase.resource.version.enums.ResourceVersionType;
import com.stowbase.user.enums.UserStatus;

import java.time.Instant;

public record ResourceVersionListResponse
(
        Long resourceVersionSeq,
        Integer userSeq,
        String userName,
        Integer tenantSeq,
        String tenantName,
        Long resourceSeq,
        Integer versionNumber,
        Long sizeByte,
        ResourceVersionType versionType,
        Integer ownerSeq,
        String ownerName,
        UserStatus ownerStatus,
        Integer ownerTenantSeq,
        String ownerTenantName,
        @StowbaseDateTimeFormat
        Instant versionRegisterDate
)
{
}
