package com.stowbase.drive.application.resource.command;

import com.stowbase.common.page.CursorType;
import com.stowbase.common.search.enums.SortOrder;
import com.stowbase.drive.partition.PartitionKey;
import com.stowbase.drive.resource.enums.FileType;
import com.stowbase.drive.resource.enums.ResourceSearchType;
import com.stowbase.drive.resource.enums.ResourceSortField;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.drive.resource.insight.DocumentTag;
import com.stowbase.drive.resource.insight.DocumentType;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import lombok.Builder;

/**
 * 인자가 많아 위치 기반 생성이 위험하므로 직접 생성하는 어댑터(MCP 툴)는 builder로 조립한다.
 * (웹 어댑터는 MapStruct RequestConverter가 이름 기반으로 생성)
 */
@Builder
public record ResourceSearchCommand(
        Integer sharedByUserSeq,
        String searchKeyword,
        Long parentFolderSeq,
        ResourceType resourceType,
        ResourceSearchType searchType,
        String ownerId,
        LocalDate startDate,
        LocalDate endDate,
        FileType fileType,
        ResourceSortField sortBy,
        SortOrder sortOrder,
        Object cursorValue,
        Long cursorId,
        CursorType cursorType,
        Integer pageSize,
        /** 소유자 사용자 ID 여럿(동명이인) — ownerId 와 같은 조건을 IN 으로. 둘 다 있으면 둘 다 만족해야 한다. AI 어시스턴트 검색 전용 */
        List<String> ownerIds,
        /** 전체 검색(ALL)만: 이 폴더·파일 아래로 제한(폴더는 하위 전체). 비면 제한 없음. AI 어시스턴트 대화 범위 */
        Set<PartitionKey> within,
        /** 전체 검색(ALL)만: AI 가 붙인 문서 종류 */
        DocumentType documentType,
        /** 전체 검색(ALL)만: AI 가 붙인 태그 — 모두 붙은 문서만 */
        Set<DocumentTag> tags) {
    public ResourceSearchCommand {
        sortOrder = SortOrder.withSortBy(sortBy, sortOrder);
        tags = tags == null ? Set.of() : Set.copyOf(tags);
    }

    public boolean filtersLabels() {
        return documentType != null || !tags.isEmpty();
    }
}
