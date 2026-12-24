package com.stowbase.application.admin.user.converter;

import com.stowbase.application.admin.user.info.AdminUserBulkStatusInfo;
import com.stowbase.application.admin.user.info.AdminUserBulkUpsertInfo;
import com.stowbase.application.admin.user.info.AdminUserListInfo;
import com.stowbase.application.admin.user.info.AdminUserLogInfo;
import com.stowbase.application.admin.user.info.AdminUserSearchInfo;
import com.stowbase.application.admin.user.info.AdminUserStorageUsageInfo;
import com.stowbase.audit.userlog.data.UserLogData;
import com.stowbase.metrics.user.result.UserStorageUsageMetricsResult;
import com.stowbase.user.admin.result.AdminUserInsertResult;
import com.stowbase.user.data.UserBulkStatusData;
import com.stowbase.user.data.UserListData;
import com.stowbase.user.data.UserSearchData;
import java.util.List;
import org.mapstruct.Mapper;

/**
 * 도메인 data → application Info 조립 전담. Info → 어댑터 응답 변환은 각 어댑터 컨버터가 담당한다.
 */
@Mapper(componentModel = "spring")
public interface AdminUserInfoConverter {

    List<AdminUserListInfo> toListInfos(List<UserListData> data);

    List<AdminUserBulkStatusInfo> toBulkStatusInfos(List<UserBulkStatusData> data);

    AdminUserStorageUsageInfo toStorageUsageInfo(UserStorageUsageMetricsResult storageUsageMetrics);

    List<AdminUserBulkUpsertInfo.InsertedUserInfo> toInsertedUserInfos(List<AdminUserInsertResult> users);

    List<AdminUserLogInfo> toLogInfos(List<UserLogData> data);

    List<AdminUserSearchInfo> toSearchInfos(List<UserSearchData> data);
}
