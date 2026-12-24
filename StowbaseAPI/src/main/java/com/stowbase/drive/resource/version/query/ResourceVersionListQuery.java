package com.stowbase.drive.resource.version.query;

import com.stowbase.common.page.query.PaginationQuery;
import com.stowbase.drive.resource.version.enums.ResourceVersionStatus;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ResourceVersionListQuery {

    private Integer userSeq;
    private Long resourceSeq;
    private Boolean isDelete;
    private ResourceVersionStatus resourceVersionStatus;
    private PaginationQuery page;
    private List<Long> resourceSeqList;
}
