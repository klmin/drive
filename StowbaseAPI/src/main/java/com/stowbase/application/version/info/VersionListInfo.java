package com.stowbase.application.version.info;

import com.stowbase.identity.user.enums.UserStatus;
import com.stowbase.resource.version.enums.ResourceVersionType;
import java.time.Instant;

public record VersionListInfo(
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
        Instant versionRegisterDate) {}
