package com.stowbase.drive.recent.query;

import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class RecentDeleteResourceQuery {
    private Integer userSeq;
    private Integer sharedByUserSeq;
    private Long resourceSeq;
    private List<Integer> excludeUserSeqList;
}
