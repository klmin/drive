package com.stowbase.mcp.tool.converter;

import com.stowbase.common.page.info.CursorPageInfo;
import com.stowbase.identity.application.apikey.info.ApiKeyListInfo;
import com.stowbase.mcp.tool.response.AdminApiKeyListToolResponse;
import java.util.List;
import org.mapstruct.Mapper;

/**
 * application Info → MCP 툴 응답 변환 전담 — 웹 어댑터의 AdminApiKeyResponseConverter 등가물.
 * 항목 필드는 ApiKeyListInfo와 이름이 전부 동일해 명시 매핑이 없다 (내부 API 명세 동형 계약 —
 * Info에만 있는 tenantSeq·tenantName은 응답 record에 필드가 없어 자연 제외).
 * 날짜 String 변환은 ToolDateTimeSupport 공용 (웹 @StowbaseDateTimeFormat 동일 포맷).
 */
@Mapper(componentModel = "spring")
public interface AdminApiKeyToolConverter extends ToolDateTimeSupport {

    List<AdminApiKeyListToolResponse.AdminApiKeyItem> toListItems(List<ApiKeyListInfo> infos);

    default AdminApiKeyListToolResponse toListResponse(CursorPageInfo<ApiKeyListInfo> pageInfo) {
        return new AdminApiKeyListToolResponse(
                toListItems(pageInfo.list()),
                pageInfo.pageSize(),
                pageInfo.nextCursor(),
                toCursorValue(pageInfo.nextCursorValue()),
                pageInfo.nextCursorType(),
                pageInfo.hasNext());
    }
}
