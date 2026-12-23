package com.stowbase.api.v1.share.response;

import com.stowbase.user.enums.UserStatus;

public record ShareUserListResponse
(
    Integer userSeq,
    String userId,
    String userName,
    UserStatus userStatus,
    Integer tenantSeq,
    String tenantName
)
{
}
