package com.stowbase.drive.starred.query;

import java.util.List;
import lombok.Builder;

@Builder
public class StarredResourcesQuery {

    private List<Long> resourceSeqList;
    private Integer userSeq;
    private Integer sharedByUserSeq;
}
