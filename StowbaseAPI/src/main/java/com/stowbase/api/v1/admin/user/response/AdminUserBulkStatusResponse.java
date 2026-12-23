package com.stowbase.api.v1.admin.user.response;

import com.stowbase.user.enums.UserStatus;

public record AdminUserBulkStatusResponse(
        Integer userSeq,
        String userId,
        UserStatus status
) {
}
