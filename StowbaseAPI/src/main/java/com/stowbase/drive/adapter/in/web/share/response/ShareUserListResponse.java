package com.stowbase.drive.adapter.in.web.share.response;

import com.stowbase.identity.user.enums.UserStatus;

public record ShareUserListResponse(
        Integer userSeq, String userId, String userName, UserStatus userStatus, Integer tenantSeq, String tenantName) {}
