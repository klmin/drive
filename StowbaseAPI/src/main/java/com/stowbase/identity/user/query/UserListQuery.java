package com.stowbase.identity.user.query;

import com.stowbase.common.page.query.CursorPaginationQuery;
import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.identity.user.enums.UserStatus;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class UserListQuery {
    private UserStatus status;
    private String userId;
    /** 이 중 하나라도 보유한 계정(tb_user_role) */
    private List<RoleType> roles;

    private Integer tenantSeq;
    private CursorPaginationQuery page;
}
