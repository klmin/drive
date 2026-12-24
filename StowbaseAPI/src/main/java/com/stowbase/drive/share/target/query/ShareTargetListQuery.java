package com.stowbase.drive.share.target.query;

import com.stowbase.common.page.query.CursorPaginationQuery;
import com.stowbase.common.search.enums.SortOrder;
import com.stowbase.drive.resource.enums.FileType;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.drive.share.target.enums.ShareTargetSortField;
import java.time.Instant;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ShareTargetListQuery {

    private Integer userSeq;
    private Boolean isDelete;
    private ResourceType resourceType;
    private FileType fileType;
    private String userId;
    private Instant from; // 기간 시작(포함) — 요청 시작일의 00:00(stowbase.time-zone)
    private Instant to; // 기간 끝(제외) — 요청 종료일 다음날 00:00
    private ShareTargetSortField sortBy;
    private SortOrder sortOrder;
    private CursorPaginationQuery page;
}
