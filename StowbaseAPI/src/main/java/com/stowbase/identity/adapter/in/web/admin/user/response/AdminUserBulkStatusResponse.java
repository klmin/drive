package com.stowbase.identity.adapter.in.web.admin.user.response;

import com.stowbase.identity.user.enums.UserStatus;

public record AdminUserBulkStatusResponse(Integer userSeq, String userId, UserStatus status) {}
