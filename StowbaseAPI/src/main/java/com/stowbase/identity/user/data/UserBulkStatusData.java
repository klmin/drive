package com.stowbase.identity.user.data;

import com.stowbase.identity.user.enums.UserStatus;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class UserBulkStatusData {
    private Integer userSeq;
    private String userId;
    private UserStatus status;
}
