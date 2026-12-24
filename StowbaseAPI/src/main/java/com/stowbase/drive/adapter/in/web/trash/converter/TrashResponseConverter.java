package com.stowbase.drive.adapter.in.web.trash.converter;

import com.stowbase.common.page.CursorApiPage;
import com.stowbase.common.page.info.CursorPageInfo;
import com.stowbase.drive.adapter.in.web.trash.response.TrashListResponse;
import com.stowbase.drive.application.trash.info.TrashListInfo;
import java.util.List;
import org.mapstruct.Mapper;

/**
 * application Info → 웹 응답 변환 전담. 도메인 data → Info 조립은 TrashInfoConverter가 담당한다.
 */
@Mapper(componentModel = "spring")
public interface TrashResponseConverter {

    List<TrashListResponse> toListResponse(List<TrashListInfo> infos);

    default CursorApiPage<?> toCursorApiPage(CursorPageInfo<?> info) {
        return CursorApiPage.of(
                info.pageSize(), info.nextCursorValue(), info.nextCursor(), info.nextCursorType(), info.hasNext());
    }
}
