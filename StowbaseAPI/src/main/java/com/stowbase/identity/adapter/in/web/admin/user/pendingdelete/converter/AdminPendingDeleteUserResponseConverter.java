package com.stowbase.identity.adapter.in.web.admin.user.pendingdelete.converter;

import com.stowbase.common.page.CursorApiPage;
import com.stowbase.common.page.info.CursorPageInfo;
import com.stowbase.identity.adapter.in.web.admin.user.pendingdelete.response.AdminPendingDeleteUserListResponse;
import com.stowbase.identity.application.admin.user.pendingdelete.info.AdminPendingDeleteUserListInfo;
import java.util.List;
import org.mapstruct.Mapper;

/**
 * application Info → 웹 응답 변환 전담. 도메인 data → Info 조립은 application의 AdminPendingDeleteUserInfoConverter가 담당한다.
 */
@Mapper(componentModel = "spring")
public interface AdminPendingDeleteUserResponseConverter {

    List<AdminPendingDeleteUserListResponse> toListResponse(List<AdminPendingDeleteUserListInfo> infos);

    default CursorApiPage<?> toCursorApiPage(CursorPageInfo<?> info) {
        return CursorApiPage.of(
                info.pageSize(), info.nextCursorValue(), info.nextCursor(), info.nextCursorType(), info.hasNext());
    }
}
