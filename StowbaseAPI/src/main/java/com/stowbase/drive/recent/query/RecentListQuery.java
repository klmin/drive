package com.stowbase.drive.recent.query;

import com.stowbase.common.page.query.CursorPaginationQuery;
import com.stowbase.drive.resource.enums.FileType;
import com.stowbase.drive.resource.enums.ResourceType;
import java.time.Instant;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class RecentListQuery {

    private Integer userSeq;
    private ResourceType resourceType;
    private String userId;
    private Instant from; // 기간 시작(포함) — 요청 시작일의 00:00(stowbase.time-zone)
    private Instant to; // 기간 끝(제외) — 요청 종료일 다음날 00:00
    private FileType fileType;
    private Boolean isDelete;
    private CursorPaginationQuery page;
}
