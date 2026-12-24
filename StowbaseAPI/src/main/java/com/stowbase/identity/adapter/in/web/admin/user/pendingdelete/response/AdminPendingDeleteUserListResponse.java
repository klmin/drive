package com.stowbase.identity.adapter.in.web.admin.user.pendingdelete.response;

import com.stowbase.common.annotation.StowbaseDateTimeFormat;
import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.identity.user.enums.UserStatus;
import java.time.Instant;
import java.util.List;

public record AdminPendingDeleteUserListResponse(
        Integer userSeq,
        String userId,
        String userName,
        UserStatus status,
        List<RoleType> roles,
        @StowbaseDateTimeFormat Instant pendingDeleteDate,
        @StowbaseDateTimeFormat Instant deleteScheduleTime,
        Integer deleteUserSeq,
        String deleteUserId,
        UserStatus deleteUserStatus) {}
