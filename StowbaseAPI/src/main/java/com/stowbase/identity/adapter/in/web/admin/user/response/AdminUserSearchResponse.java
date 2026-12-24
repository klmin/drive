package com.stowbase.identity.adapter.in.web.admin.user.response;

import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.identity.user.enums.UserStatus;
import java.util.List;

public record AdminUserSearchResponse(
        Integer userSeq,
        String userId,
        String userName,
        UserStatus status,
        List<RoleType> roles,
        Boolean isProtected) {}
