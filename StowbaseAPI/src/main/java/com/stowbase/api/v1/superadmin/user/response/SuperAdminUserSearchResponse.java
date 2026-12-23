package com.stowbase.api.v1.superadmin.user.response;

import com.stowbase.user.enums.RoleType;
import com.stowbase.user.enums.UserStatus;

import java.util.List;

public record SuperAdminUserSearchResponse(
        Integer userSeq,
        String userId,
        String userName,
        UserStatus status,
        List<RoleType> roles,
        Boolean isProtected
) {
}
