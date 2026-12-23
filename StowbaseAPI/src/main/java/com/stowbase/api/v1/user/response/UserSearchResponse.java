package com.stowbase.api.v1.user.response;

import com.stowbase.user.enums.UserStatus;

public record UserSearchResponse
(
    Integer userSeq,
    String userId,
    String userName,
    UserStatus status,
    Integer tenantSeq,
    String tenantName
)
{
}
