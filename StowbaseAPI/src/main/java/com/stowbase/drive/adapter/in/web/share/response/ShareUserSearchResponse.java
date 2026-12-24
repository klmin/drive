package com.stowbase.drive.adapter.in.web.share.response;

import com.stowbase.identity.user.enums.UserStatus;
import java.util.List;

public record ShareUserSearchResponse(List<UserSearchItem> items) {
    public record UserSearchItem(
            Integer userSeq,
            String userId,
            String userName,
            UserStatus userStatus,
            Integer tenantSeq,
            String tenantName) {}
}
