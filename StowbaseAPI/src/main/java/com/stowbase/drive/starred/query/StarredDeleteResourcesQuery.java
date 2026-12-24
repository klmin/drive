package com.stowbase.drive.starred.query;

import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class StarredDeleteResourcesQuery {
    private Integer userSeq;
    private Integer sharedByUserSeq;
    private List<Long> resourceSeqList;
    private List<Integer> excludeUserSeqList;
    private Integer tenantSeq;
}
