package com.stowbase.identity.adapter.in.web.user.response;

import com.stowbase.identity.user.enums.UserStatus;

public record UserSearchResponse(
        Integer userSeq, String userId, String userName, UserStatus status, Integer tenantSeq, String tenantName) {}
