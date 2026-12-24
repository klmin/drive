package com.stowbase.drive.share.data;

import com.stowbase.identity.user.enums.UserStatus;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class ShareUserData {
    private Integer userSeq;
    private String userId;
    private String userName;
    private UserStatus userStatus;
    private Integer tenantSeq;
    private String tenantName;
}
