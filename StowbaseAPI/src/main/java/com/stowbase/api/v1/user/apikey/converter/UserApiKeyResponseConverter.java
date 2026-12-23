package com.stowbase.api.v1.user.apikey.converter;

import com.stowbase.api.v1.user.apikey.response.ApiKeyListResponse;
import com.stowbase.api.page.CursorApiPage;
import com.stowbase.application.apikey.info.ApiKeyListInfo;
import com.stowbase.application.page.CursorPageInfo;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring")
public interface UserApiKeyResponseConverter {

    List<ApiKeyListResponse> toListResponse(List<ApiKeyListInfo> infos);

    default CursorApiPage<?> toCursorApiPage(CursorPageInfo<?> info) {
        return CursorApiPage.of(info.pageSize(), info.nextCursorValue(), info.nextCursor(), info.nextCursorType(), info.hasNext());
    }
}
