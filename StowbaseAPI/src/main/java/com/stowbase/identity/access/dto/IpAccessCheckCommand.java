package com.stowbase.identity.access.dto;

import com.stowbase.identity.user.enums.RoleType;

public record IpAccessCheckCommand(String clientIp, RoleType roleType, int tenantSeq) {}
