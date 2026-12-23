package com.stowbase.api.v1.admin.user.pendingdelete.response;

import com.stowbase.global.annotation.StowbaseDateTimeFormat;
import com.stowbase.user.enums.RoleType;
import com.stowbase.user.enums.UserStatus;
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
