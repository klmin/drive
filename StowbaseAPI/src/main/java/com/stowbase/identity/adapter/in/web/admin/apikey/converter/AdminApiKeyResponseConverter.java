package com.stowbase.identity.adapter.in.web.admin.apikey.converter;

import com.stowbase.common.page.CursorApiPage;
import com.stowbase.common.page.info.CursorPageInfo;
import com.stowbase.identity.adapter.in.web.admin.apikey.response.ApiKeyListResponse;
import com.stowbase.identity.application.apikey.info.ApiKeyListInfo;
import java.util.List;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface AdminApiKeyResponseConverter {

    List<ApiKeyListResponse> toListResponse(List<ApiKeyListInfo> infos);

    default CursorApiPage<?> toCursorApiPage(CursorPageInfo<?> info) {
        return CursorApiPage.of(
                info.pageSize(), info.nextCursorValue(), info.nextCursor(), info.nextCursorType(), info.hasNext());
    }
}
