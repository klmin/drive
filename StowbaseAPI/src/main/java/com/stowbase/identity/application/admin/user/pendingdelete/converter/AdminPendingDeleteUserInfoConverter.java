package com.stowbase.identity.application.admin.user.pendingdelete.converter;

import com.stowbase.identity.application.admin.user.pendingdelete.info.AdminPendingDeleteUserListInfo;
import com.stowbase.identity.user.data.UserPendingDeleteData;
import java.util.List;
import org.mapstruct.Mapper;

/**
 * 도메인 data → application Info 조립 전담. Info → 웹 응답 변환은 api.v1 AdminPendingDeleteUserResponseConverter가 담당한다.
 */
@Mapper(componentModel = "spring")
public interface AdminPendingDeleteUserInfoConverter {

    List<AdminPendingDeleteUserListInfo> toListInfos(List<UserPendingDeleteData> list);
}
