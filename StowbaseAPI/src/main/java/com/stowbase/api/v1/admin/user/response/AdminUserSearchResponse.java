package com.stowbase.api.v1.admin.user.response;

import com.stowbase.user.enums.RoleType;
import com.stowbase.user.enums.UserStatus;

import java.util.List;

public record AdminUserSearchResponse(
        Integer userSeq,
        String userId,
        String userName,
        UserStatus status,
        List<RoleType> roles,
        Boolean isProtected
) {
}
