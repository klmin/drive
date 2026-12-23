package com.stowbase.access.dto;

import com.stowbase.user.enums.RoleType;

public record IpAccessCheckCommand
(
    String clientIp,
    RoleType roleType,
    int tenantSeq
)
{
}
