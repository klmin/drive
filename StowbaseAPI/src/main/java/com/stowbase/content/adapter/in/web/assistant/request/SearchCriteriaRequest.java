package com.stowbase.content.adapter.in.web.assistant.request;

import com.stowbase.common.search.enums.SortOrder;
import com.stowbase.content.docai.assistant.search.FileSearchCriteria;
import com.stowbase.content.docai.assistant.search.Period;
import com.stowbase.drive.resource.enums.FileType;
import com.stowbase.drive.resource.enums.ResourceSortField;
import com.stowbase.drive.resource.enums.ResourceType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/** 칩을 지우고 다시 찾을 때 — 직전 턴의 criteria 에서 지운 것만 뺀 값. 서버가 다시 검증한다(소유자는 ID 로 테넌트 재확인) */
@Schema(
        description =
                "Search conditions edited from a previous turn's criteria. The server searches with them directly, without AI.")
public record SearchCriteriaRequest(
        String keyword,
        FileType fileType,
        ResourceType resourceType,

        @Schema(description = "Owner as the user said it (shown when no user matched).")
        String ownerQuery,

        @Schema(description = "Owner user IDs from criteria.owners — keep the ones to search by.")
        List<String> ownerIds,

        Period period,

        @Schema(description = "Modified from (inclusive). Both from and to, or neither.")
        LocalDate from,

        @Schema(description = "Modified to (inclusive).") LocalDate to,
        ResourceSortField sortBy,
        SortOrder sortOrder) {

    public FileSearchCriteria toCriteria() {
        List<FileSearchCriteria.Owner> owners = ownerIds == null
                ? List.of()
                : ownerIds.stream()
                        .filter(Objects::nonNull)
                        .map(id -> new FileSearchCriteria.Owner(id, null))
                        .toList();
        return new FileSearchCriteria(
                keyword, fileType, resourceType, ownerQuery, owners, period, from, to, sortBy, sortOrder);
    }
}
