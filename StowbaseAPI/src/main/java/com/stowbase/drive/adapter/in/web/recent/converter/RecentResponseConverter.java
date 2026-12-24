package com.stowbase.drive.adapter.in.web.recent.converter;

import com.stowbase.common.page.CursorApiPage;
import com.stowbase.common.page.info.CursorPageInfo;
import com.stowbase.drive.adapter.in.web.recent.response.RecentListResponse;
import com.stowbase.drive.application.recent.info.RecentListInfo;
import java.util.List;
import org.mapstruct.Mapper;

/**
 * application Info → 웹 응답 변환 전담. 도메인 data → Info 조립은 RecentInfoConverter가 담당한다.
 */
@Mapper(componentModel = "spring")
public interface RecentResponseConverter {

    List<RecentListResponse> toListResponse(List<RecentListInfo> infos);

    default CursorApiPage<?> toCursorApiPage(CursorPageInfo<?> info) {
        return CursorApiPage.of(
                info.pageSize(), info.nextCursorValue(), info.nextCursor(), info.nextCursorType(), info.hasNext());
    }
}
