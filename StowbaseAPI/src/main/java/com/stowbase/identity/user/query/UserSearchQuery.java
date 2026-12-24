package com.stowbase.identity.user.query;

import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.identity.user.enums.UserStatus;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class UserSearchQuery {
    private String searchKeyword;
    private RoleType roleType;
    private List<UserStatus> userStatuses;
    private Integer requestUserSeq;
    private Integer tenantSeq;
}
