package com.stowbase.mcp.tool.converter;

import com.stowbase.common.page.info.CursorPageInfo;
import com.stowbase.drive.application.share.info.SharedListInfo;
import com.stowbase.mcp.tool.response.SharedListToolResponse;
import com.stowbase.mcp.util.McpUrls;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * application Info → MCP 툴 응답 변환 전담 — 웹 어댑터의 SharedResponseConverter 등가물.
 * 항목 필드는 SharedListInfo와 이름이 전부 동일해 명시 매핑이 없다 (내부 API 명세 동형 계약).
 * 날짜 String 변환은 ToolDateTimeSupport 공용 (웹 @StowbaseDateTimeFormat 동일 포맷).
 * webViewUrl 조립은 어댑터(툴)가 넘긴 웹 베이스 URL로 여기서 항목별 확정한다 — 파일은 미리보기, 폴더는 폴더 열람 링크.
 */
@Mapper(componentModel = "spring")
public interface SharedToolConverter extends ToolDateTimeSupport {

    @Mapping(target = "webViewUrl", source = "webViewUrl")
    SharedListToolResponse.SharedItem toListItem(SharedListInfo info, String webViewUrl);

    default SharedListToolResponse toListResponse(
            CursorPageInfo<SharedListInfo> pageInfo, String webBaseUrl, int requestUserSeq) {
        // ss는 접근 스코프(sharedByUserSeq ?? userSeq — 프런트 PreviewDialog 동형). 표시용 ownerSeq가 아니다
        List<SharedListToolResponse.SharedItem> items = pageInfo.list().stream()
                .map(info -> toListItem(
                        info,
                        McpUrls.webViewUrl(
                                webBaseUrl,
                                info.resourceType(),
                                info.resourceSeq(),
                                info.sharedByUserSeq() != null ? info.sharedByUserSeq() : info.userSeq(),
                                requestUserSeq)))
                .toList();
        return new SharedListToolResponse(
                items,
                pageInfo.pageSize(),
                pageInfo.nextCursor(),
                toCursorValue(pageInfo.nextCursorValue()),
                pageInfo.nextCursorType(),
                pageInfo.hasNext());
    }
}
