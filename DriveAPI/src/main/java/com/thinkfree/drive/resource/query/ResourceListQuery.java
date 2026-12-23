package com.thinkfree.drive.resource.query;

import com.thinkfree.drive.api.page.query.CursorPaginationQuery;
import com.thinkfree.drive.common.search.enums.FileType;
import com.thinkfree.drive.common.search.enums.SortOrder;
import com.thinkfree.drive.docai.label.DocumentLabelFilter;
import com.thinkfree.drive.partition.PartitionKey;
import com.thinkfree.drive.resource.enums.ResourceSearchType;
import com.thinkfree.drive.resource.enums.ResourceSortField;
import com.thinkfree.drive.resource.enums.ResourceType;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

@Builder
@Getter
public class ResourceListQuery {
    private Integer userSeq;

    @Setter
    private Integer requestUserSeq;

    private String searchKeyword;
    private Long parentFolderSeq;
    private ResourceType resourceType;
    private Boolean isDelete;
    private ResourceSearchType searchType;
    private String userId;
    private Instant from; // 기간 시작(포함) — 요청 시작일의 00:00(drive.time-zone)
    private Instant to; // 기간 끝(제외) — 요청 종료일 다음날 00:00
    private FileType fileType;
    private ResourceSortField sortBy;
    private SortOrder sortOrder;
    private CursorPaginationQuery page;
    /** 전체 검색: 본문이 검색어와 맞은 파일(문서 AI 색인) — 이름 LIKE 와 OR 로 묶는다. 비었으면 이름만 */
    @Setter
    private Set<Long> contentMatchSeqs;
    /** 소유자 ID 여럿(IN) — userId 와 함께 오면 둘 다 만족 */
    private List<String> userIds;
    /** 전체 검색만: 이 리소스(폴더는 하위 트리 전체) 안으로 제한. 비면 제한 없음 */
    private Set<PartitionKey> within;
    /** 전체 검색만: AI 분류로 거르기. null 이면 조건 없음 */
    @Setter
    private DocumentLabelFilter labelFilter;
}
