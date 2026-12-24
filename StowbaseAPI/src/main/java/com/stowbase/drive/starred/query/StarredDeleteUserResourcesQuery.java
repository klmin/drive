package com.stowbase.drive.starred.query;

import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class StarredDeleteUserResourcesQuery {
    private Integer userSeq;
    private Integer sharedByUserSeq;
    private List<Long> resourceSeqList;
}
