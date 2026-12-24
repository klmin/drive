package com.stowbase.drive.recent.query;

import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class RecentDeleteUserResourcesQuery {
    private Integer userSeq;
    private Integer sharedByUserSeq;
    private List<Long> resourceSeqList;
}
