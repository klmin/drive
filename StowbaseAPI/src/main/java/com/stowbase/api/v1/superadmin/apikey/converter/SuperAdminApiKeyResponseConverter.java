package com.stowbase.api.v1.superadmin.apikey.converter;

import com.stowbase.api.v1.superadmin.apikey.response.ApiKeyListResponse;
import com.stowbase.application.apikey.info.ApiKeyListInfo;
import com.stowbase.common.page.CursorApiPage;
import com.stowbase.common.page.info.CursorPageInfo;
import java.util.List;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface SuperAdminApiKeyResponseConverter {

    List<ApiKeyListResponse> toListResponse(List<ApiKeyListInfo> infos);

    default CursorApiPage<?> toCursorApiPage(CursorPageInfo<?> info) {
        return CursorApiPage.of(
                info.pageSize(), info.nextCursorValue(), info.nextCursor(), info.nextCursorType(), info.hasNext());
    }
}
