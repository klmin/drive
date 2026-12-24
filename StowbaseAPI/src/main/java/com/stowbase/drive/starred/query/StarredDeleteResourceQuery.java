package com.stowbase.drive.starred.query;

import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class StarredDeleteResourceQuery {
    private Integer userSeq;
    private Integer sharedByUserSeq;
    private Long resourceSeq;
    private List<Integer> excludeUserSeqList;
}
