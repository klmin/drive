package com.stowbase.api.v1.admin.user.converter;

import com.stowbase.api.v1.admin.user.response.AdminUserBulkStatusResponse;
import com.stowbase.api.v1.admin.user.response.AdminUserBulkUpsertResponse;
import com.stowbase.api.v1.admin.user.response.AdminUserListResponse;
import com.stowbase.api.v1.admin.user.response.AdminUserLogResponse;
import com.stowbase.api.v1.admin.user.response.AdminUserSearchResponse;
import com.stowbase.api.v1.admin.user.response.AdminUserStorageUsageResponse;
import com.stowbase.application.admin.user.info.AdminUserBulkStatusInfo;
import com.stowbase.application.admin.user.info.AdminUserBulkUpsertInfo;
import com.stowbase.application.admin.user.info.AdminUserListInfo;
import com.stowbase.application.admin.user.info.AdminUserLogInfo;
import com.stowbase.application.admin.user.info.AdminUserSearchInfo;
import com.stowbase.application.admin.user.info.AdminUserStorageUsageInfo;
import com.stowbase.common.page.CursorApiPage;
import com.stowbase.common.page.info.CursorPageInfo;
import java.util.List;
import org.mapstruct.Mapper;

/**
 * application Info → 웹 응답 변환 전담. 도메인 data → Info 조립은 application의 AdminUserInfoConverter가 담당한다.
 */
@Mapper(componentModel = "spring")
public interface AdminUserResponseConverter {

    List<AdminUserListResponse> toListResponse(List<AdminUserListInfo> infos);

    List<AdminUserBulkStatusResponse> toBulkStatusResponse(List<AdminUserBulkStatusInfo> infos);

    AdminUserStorageUsageResponse toAdminUserStorageUsageResponse(AdminUserStorageUsageInfo info);

    AdminUserBulkUpsertResponse toBulkUpsertResponse(AdminUserBulkUpsertInfo info);

    List<AdminUserLogResponse> toAdminUserLogResponse(List<AdminUserLogInfo> infos);

    List<AdminUserSearchResponse> toSearchResponse(List<AdminUserSearchInfo> infos);

    default CursorApiPage<?> toCursorApiPage(CursorPageInfo<?> info) {
        return CursorApiPage.of(
                info.pageSize(), info.nextCursorValue(), info.nextCursor(), info.nextCursorType(), info.hasNext());
    }
}
