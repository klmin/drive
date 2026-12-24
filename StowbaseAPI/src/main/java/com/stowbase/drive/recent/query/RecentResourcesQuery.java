package com.stowbase.drive.recent.query;

import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class RecentResourcesQuery {

    private List<Long> resourceSeqList;
    private Integer userSeq;
    private Integer sharedByUserSeq;
}
