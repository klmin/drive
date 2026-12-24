package com.stowbase.drive.starred.query;

import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class StarredDeleteResourceSeqListQuery {
    private List<Long> resourceSeqList;
    private Integer ownerSeq;
}
