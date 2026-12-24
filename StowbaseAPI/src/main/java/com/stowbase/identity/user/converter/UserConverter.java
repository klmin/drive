package com.stowbase.identity.user.converter;

import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.identity.user.enums.UserStatus;
import com.stowbase.identity.user.query.UserMfaQuery;
import com.stowbase.identity.user.query.UserSearchQuery;
import com.stowbase.identity.user.query.UserTenantSearchQuery;
import com.stowbase.identity.user.query.UserVisibleQuery;
import java.time.Instant;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(
        componentModel = "spring",
        imports = {Instant.class})
public interface UserConverter {

    default UserVisibleQuery toUserVisibleQuery(List<Integer> userSeqList) {
        return UserVisibleQuery.builder().userSeqList(userSeqList).build();
    }

    UserSearchQuery toUserSearchQuery(
            String searchKeyword, RoleType roleType, List<UserStatus> userStatuses, Integer tenantSeq);

    UserSearchQuery toOwnerSearchQuery(
            String searchKeyword, RoleType roleType, List<UserStatus> userStatuses, Integer requestUserSeq);

    @Mapping(target = "mfaSetupDate", expression = "java(java.time.Instant.now())")
    UserMfaQuery toSetupMfaQuery(int userSeq, String mfaSecretKey);

    UserMfaQuery toConfirmMfaQuery(int userSeq, Instant mfaConfirmDate, Instant cutoffAt);

    UserMfaQuery toClearPendingMfaQuery(Instant cutoffAt, int updateUserSeq);

    UserTenantSearchQuery toUserTenantSearchQuery(
            String searchKeyword, Integer tenantSeq, List<RoleType> roleTypes, List<UserStatus> userStatuses);
}
