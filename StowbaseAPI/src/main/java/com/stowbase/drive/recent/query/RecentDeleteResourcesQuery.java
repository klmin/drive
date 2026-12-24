package com.stowbase.drive.recent.query;

import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class RecentDeleteResourcesQuery {
    private Integer userSeq;
    private Integer sharedByUserSeq;
    private List<Long> resourceSeqList;
    private List<Integer> excludeUserSeqList;
    private Integer tenantSeq;
}
